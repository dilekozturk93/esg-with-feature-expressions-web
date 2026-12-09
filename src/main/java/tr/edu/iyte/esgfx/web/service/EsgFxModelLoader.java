package tr.edu.iyte.esgfx.web.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import tr.edu.iyte.esgfx.api.LoadedSplModel;
import tr.edu.iyte.esgfx.api.SingleProductTestGenerationAPI;
import tr.edu.iyte.esgfx.model.featuremodel.Feature;

/**
 * Loads a feature model and ESG-Fx pair, either from the bundled examples or
 * from content supplied with the request.
 *
 * <p>The bundled examples travel inside the jar rather than being read from the
 * submodule's working tree, so the packaged application runs from any directory
 * — which is what a container image and a downloaded artifact both need. The
 * build copies them in from the submodule, which stays their source of truth.
 */
@Service
public class EsgFxModelLoader {

    private static final Logger LOG = LoggerFactory.getLogger(EsgFxModelLoader.class);

    /** Generous next to the bundled examples, whose largest pair is under 40 KB. */
    public static final int MAX_MODEL_BYTES = 1024 * 1024;

    /** How many names a message lists before it says how many more there are. */
    private static final int NAMES_IN_A_MESSAGE = 8;
    private static final int EVENTS_OF_A_FEATURE = 2;

    private static final String DOCTYPE_REFUSAL = " must not declare a document type "
            + "(<!DOCTYPE ...>). It is not needed for a feature model or an ESG-Fx, "
            + "and it is a common vehicle for reading files off the server.";

    private static final Map<String, ExampleFiles> EXAMPLES = Map.of(
            "SVM", new ExampleFiles("examples/SVM/SVM_ESGFx.mxe", "examples/SVM/configs/model.xml"),
            "eM", new ExampleFiles("examples/eM/eM_ESGFx.mxe", "examples/eM/configs/model.xml"),
            "El", new ExampleFiles("examples/El/El_ESGFx.mxe", "examples/El/configs/model.xml"));

    private final UvlConverter uvlConverter;

    public EsgFxModelLoader(UvlConverter uvlConverter) {
        this.uvlConverter = uvlConverter;
    }

    public LoadedSplModel load(String shortName) {
        ExampleFiles files = examplesFor(shortName);
        try {
            return stageAndLoad(readResource(files.featureModel()), readResource(files.mxe()));
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load example " + shortName, e);
        }
    }

    /** The example's feature model as written, for callers that need what the graph export drops. */
    public String featureModelXmlOf(String shortName) {
        return readResource(examplesFor(shortName).featureModel());
    }

    /**
     * Loads a model supplied with the request.
     */
    public LoadedSplModel loadFromContent(String featureModel, String esgFxXml) {
        String featureModelXml = asFeatureIdeXml(featureModel);
        requireWithinLimit(esgFxXml, "ESG-Fx");
        // The engine's own XML parsers resolve external entities, so an upload
        // that declares a DOCTYPE could read a file off the server or reach out
        // over the network (an XXE attack). Neither a FeatureIDE model nor an
        // mxGraph export carries a DOCTYPE, so the safe and simple boundary is
        // to refuse any upload that does — checked here, before the content is
        // ever handed to the engine.
        requireNoDocumentType(featureModelXml, "Feature model");
        requireNoDocumentType(esgFxXml, "ESG-Fx");
        requireRootElement(featureModelXml, "Feature model", "a FeatureIDE feature model",
                "featureModel", "extendedFeatureModel");
        requireRootElement(esgFxXml, "ESG-Fx", "an ESG-Fx (a Test Suite Designer .mxe file, "
                + "or an ESG-Fx.xml downloaded from this tool)", "mxGraphModel");
        requireSameProductLine(featureModelXml, esgFxXml);
        try {
            return stageAndLoad(featureModelXml, esgFxXml);
        } catch (InvalidModelException | IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new InvalidModelException(
                    "The uploaded files could not be read as a feature model and an ESG-Fx. "
                            + rootMessage(e));
        }
    }

    /**
     * A feature model as it was handed in, as the FeatureIDE XML everything
     * else reads. A model in the Universal Variability Language is translated;
     * FeatureIDE XML is returned as it is. This is the one place the two
     * formats meet, so every request that carries a model accepts either.
     */
    public String asFeatureIdeXml(String featureModel) {
        return read(featureModel).featureIdeXml();
    }

    /** The same, together with what the translation of a UVL model left out or rewrote. */
    public UvlConverter.Translation read(String featureModel) {
        requireWithinLimit(featureModel, "Feature model");
        if (!UvlConverter.looksLikeUvl(featureModel)) {
            return new UvlConverter.Translation(featureModel, List.of());
        }
        UvlConverter.Translation translation = uvlConverter.translate(featureModel);
        // The model is kept, and sent with every later request, in the
        // FeatureIDE format, which is several times longer than UVL. A UVL
        // file within the limit whose translation is not is refused here,
        // with a message about the translation and not about the file.
        int translatedBytes = translation.featureIdeXml().getBytes(StandardCharsets.UTF_8).length;
        if (translatedBytes > MAX_MODEL_BYTES) {
            throw new InvalidModelException("The UVL feature model is too large: translated to the "
                    + "FeatureIDE format, in which the tool keeps it, it takes " + (translatedBytes / 1024)
                    + " KB, above the " + (MAX_MODEL_BYTES / 1024) + " KB limit.");
        }
        return translation;
    }

    /**
     * The engine's converter reads from paths rather than streams, so the content
     * is staged in a temporary directory that is removed before returning —
     * nothing about a request outlives it, which is what keeps the service
     * stateless whether the model came from the jar or from an upload.
     */
    private LoadedSplModel stageAndLoad(String featureModelXml, String esgFxXml) throws Exception {
        Path directory = null;
        try {
            directory = Files.createTempDirectory("esgfx-model");
            Path featureModelPath = directory.resolve("model.xml");
            Path esgFxPath = directory.resolve("model.mxe");
            Files.writeString(featureModelPath, featureModelXml, StandardCharsets.UTF_8);
            Files.writeString(esgFxPath, esgFxXml, StandardCharsets.UTF_8);

            LoadedSplModel model = SingleProductTestGenerationAPI.load(
                    featureModelPath.toString(), esgFxPath.toString());
            requireUsable(model);
            return model;
        } catch (IOException e) {
            throw new IllegalStateException("Could not stage the model", e);
        } finally {
            deleteRecursively(directory);
        }
    }

    private static ExampleFiles examplesFor(String shortName) {
        ExampleFiles files = EXAMPLES.get(shortName);
        if (files == null) {
            throw new IllegalArgumentException("Unknown example: " + shortName);
        }
        return files;
    }

    private static String readResource(String path) {
        // Pinned to this class's loader on purpose. Generation runs on a worker
        // thread of its own (GenerationRunner), whose context class loader need
        // not be the one Spring Boot's executable jar launches with; the default
        // lookup would then not see BOOT-INF/classes, a miss that only appears
        // once the application is packaged.
        try (InputStream in = new ClassPathResource(path,
                EsgFxModelLoader.class.getClassLoader()).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Bundled example resource is missing: " + path
                    + ". The build copies these in from lib/esg-core; check that the submodule "
                    + "was checked out before packaging.", e);
        }
    }

    /**
     * Well-formed XML in the wrong shape parses without complaint and yields an
     * empty model, which only fails much later and as a server error. Catching
     * it here turns it into an answer the caller can act on.
     */
    private static void requireUsable(LoadedSplModel model) {
        if (model.getFeatureModel() == null || model.getFeatureModel().getRoot() == null) {
            throw new InvalidModelException(
                    "No feature model was found in the uploaded file. It should be FeatureIDE XML "
                            + "with a <featureModel> root.");
        }
        if (model.getFeatureExpressionMap() == null || model.getFeatureExpressionMap().isEmpty()) {
            throw new InvalidModelException("The uploaded feature model declares no features.");
        }
        if (model.getEsgFx() == null || model.getEsgFx().getVertexList().isEmpty()) {
            throw new InvalidModelException(
                    "No ESG-Fx was found in the uploaded file. It should be an .mxe graph.");
        }

        // A feature only reaches generation through the events it labels: the
        // expression map is built from the ESG-Fx, so a concrete feature no event
        // mentions cannot be selected or shown, while the feature model would
        // still count the products that differ in it. Caught here, it is an
        // answer rather than a list of products that look the same.
        List<String> unusedFeatures = new ArrayList<>();
        for (Feature feature : model.getFeatureModel().getFeatureSet()) {
            if (!feature.isAbstract() && !model.getFeatureExpressionMap().containsKey(feature.getName())) {
                unusedFeatures.add(feature.getName());
            }
        }
        if (!unusedFeatures.isEmpty()) {
            throw new InvalidModelException("These features label no event: "
                    + String.join(", ", unusedFeatures)
                    + ". Every concrete feature must appear in at least one event's feature "
                    + "expression, or be marked abstract.");
        }
    }

    private static void requireWithinLimit(String content, String what) {
        if (content == null || content.isBlank()) {
            throw new InvalidModelException(what + " file is missing or empty.");
        }
        if (content.getBytes(StandardCharsets.UTF_8).length > MAX_MODEL_BYTES) {
            throw new InvalidModelException(what + " file is larger than the "
                    + (MAX_MODEL_BYTES / 1024) + " KB limit.");
        }
    }

    /**
     * Refuses a file that declares a document type, the vehicle of an external
     * entity (XXE) attack. The engine's own parsers resolve external entities,
     * so this has to happen before the content reaches them. A file that is
     * merely not well-formed passes here; the next check names it.
     */
    private static void requireNoDocumentType(String xml, String what) {
        // Looked for in the text first: depending on where the declaration
        // sits, the parser refuses it with an internal error ("Scanner State
        // 24 not Recognized") that tells the reader nothing.
        if (xml.toLowerCase(Locale.ROOT).contains("<!doctype")) {
            throw new InvalidModelException(what + DOCTYPE_REFUSAL);
        }
        try {
            SafeXml.parse(xml);
        } catch (SAXException e) {
            String message = String.valueOf(e.getMessage());
            if (message.contains("DOCTYPE") || message.contains("DTD")) {
                throw new InvalidModelException(what + DOCTYPE_REFUSAL);
            }
        }
    }

    /**
     * A file of the wrong kind is named as such. The engine's readers assume
     * they were given the right kind of file, so a well-formed XML file that is
     * something else reached them and failed deep inside, with a message about
     * the reader and not about the file, and sometimes one that blamed the
     * other file of the pair.
     */
    private static void requireRootElement(String xml, String what, String expected, String... rootNames) {
        String root;
        try {
            root = SafeXml.parse(xml).getDocumentElement().getNodeName();
        } catch (SAXException e) {
            throw new InvalidModelException(what + " file is not well-formed XML, so it cannot be "
                    + expected + ". " + rootMessage(e));
        }
        if (!List.of(rootNames).contains(root)) {
            throw new InvalidModelException(what + " file is not " + expected + ": its outermost element is <"
                    + root + ">, where <" + rootNames[0] + "> is expected.");
        }
    }

    /**
     * The two files have to describe the same product line: the feature
     * expression of an event names a feature of the feature model. The engine
     * assumes this, so an ESG-Fx given with the feature model of another
     * product line, or one whose feature was renamed or removed in the feature
     * model, failed inside the engine with a message about a null name. Checked
     * here, the answer names the features and the events concerned.
     */
    private static void requireSameProductLine(String featureModelXml, String esgFxXml) {
        Document featureModel = SafeXml.parseOrNull(featureModelXml);
        Document esgFx = SafeXml.parseOrNull(esgFxXml);
        if (featureModel == null || esgFx == null) {
            return; // not well-formed: the engine reports that
        }

        Set<String> features = new HashSet<>();
        NodeList structs = featureModel.getElementsByTagName("struct");
        for (int i = 0; i < structs.getLength(); i++) {
            NodeList below = ((Element) structs.item(i)).getElementsByTagName("*");
            for (int j = 0; j < below.getLength(); j++) {
                String name = ((Element) below.item(j)).getAttribute("name").trim();
                if (!name.isEmpty()) {
                    features.add(name);
                }
            }
        }
        if (features.isEmpty()) {
            return; // no feature tree: reported when the model is loaded
        }

        // Kept in the order of the file, each once.
        Set<String> withoutExpression = new LinkedHashSet<>();
        Map<String, List<String>> eventsOfUnknownFeature = new LinkedHashMap<>();
        int events = 0;
        int eventsWithUnknownFeature = 0;
        NodeList nodes = esgFx.getElementsByTagName("de.upb.adt.tsd.EventNode");
        for (int i = 0; i < nodes.getLength(); i++) {
            // A name drawn on several lines carries the line breaks.
            String label = ((Element) nodes.item(i)).getAttribute("name")
                    .replaceAll("\\s+", " ").trim();
            if (label.isEmpty() || label.equals("[") || label.equals("]")) {
                continue;
            }
            events++;
            int slash = label.indexOf('/');
            String event = slash < 0 ? label : label.substring(0, slash).trim();
            String expression = slash < 0 ? "" : label.substring(slash + 1).trim();
            String feature = expression.startsWith("!") ? expression.substring(1).trim() : expression;
            if (feature.isEmpty()) {
                withoutExpression.add(event);
            } else if (!features.contains(feature)) {
                eventsOfUnknownFeature.computeIfAbsent(feature, key -> new ArrayList<>()).add(event);
                eventsWithUnknownFeature++;
            }
        }

        if (!withoutExpression.isEmpty()) {
            throw new InvalidModelException("These events of the ESG-Fx have no feature expression: "
                    + listed(new ArrayList<>(withoutExpression))
                    + ". Every event is written as event/Feature or event/!Feature, with a feature "
                    + "of the feature model.");
        }
        if (eventsOfUnknownFeature.isEmpty()) {
            return;
        }
        List<String> unknown = new ArrayList<>(eventsOfUnknownFeature.keySet());
        if (eventsWithUnknownFeature == events) {
            throw new InvalidModelException("The feature model and the ESG-Fx do not belong to the "
                    + "same product line: none of the features the events of the ESG-Fx name ("
                    + listed(unknown) + ") is a feature of the feature model. Give the feature "
                    + "model and the ESG-Fx of the same product line.");
        }
        List<String> details = new ArrayList<>();
        for (String feature : unknown) {
            List<String> named = eventsOfUnknownFeature.get(feature);
            details.add(feature + (named.size() == 1 ? " (event " : " (events ")
                    + listed(named, EVENTS_OF_A_FEATURE) + ")");
        }
        throw new InvalidModelException("The feature model and the ESG-Fx do not agree: "
                + (unknown.size() == 1 ? "the ESG-Fx names a feature that is" : "the ESG-Fx names "
                + unknown.size() + " features that are")
                + " not in the feature model: " + listed(details)
                + ". The feature expression of every event must name a feature of the feature model; "
                + "check the spelling, upper and lower case included.");
    }

    private static String listed(List<String> names) {
        return listed(names, NAMES_IN_A_MESSAGE);
    }

    private static String listed(List<String> names, int limit) {
        if (names.size() <= limit) {
            return String.join(", ", names);
        }
        return String.join(", ", names.subList(0, limit)) + " and " + (names.size() - limit) + " more";
    }

    private static String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }

    private static void deleteRecursively(Path directory) {
        if (directory == null) {
            return;
        }
        try (var paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // A leftover temp file is harmless; the OS reclaims it.
                }
            });
        } catch (IOException e) {
            LOG.debug("A temporary model directory could not be removed: {}", directory, e);
        }
    }

    private record ExampleFiles(String mxe, String featureModel) {
    }
}
