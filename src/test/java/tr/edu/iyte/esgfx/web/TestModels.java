package tr.edu.iyte.esgfx.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The model files the tests read, and small models built to order.
 *
 * <p>The files are the ones the manual acceptance test plan uses
 * ({@code docs/test-inputs}) and the subject models of the engine repository
 * ({@code lib/esg-core/files/Cases}); the tests run from the project
 * directory, as Maven runs them.
 */
public final class TestModels {

    private static final Path TEST_INPUTS = Path.of("docs", "test-inputs");
    private static final Path CASES = Path.of("lib", "esg-core", "files", "Cases");

    private TestModels() {
    }

    /** A file of {@code docs/test-inputs}. */
    public static String testInput(String fileName) {
        return read(TEST_INPUTS.resolve(fileName));
    }

    /** A file of a subject product line, by its path below {@code files/Cases}. */
    public static String caseFile(String relativePath) {
        return read(CASES.resolve(relativePath));
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Test model not found: " + path.toAbsolutePath()
                    + ". The engine submodule must be checked out.", e);
        }
    }

    /**
     * A feature model in FeatureIDE XML: an abstract root with the given
     * concrete features as its optional children.
     */
    public static String featureModelOf(String root, String... features) {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<featureModel>\n<struct>\n");
        xml.append("<and abstract=\"true\" mandatory=\"true\" name=\"").append(root).append("\">\n");
        for (String feature : features) {
            xml.append("<feature name=\"").append(feature).append("\"/>\n");
        }
        return xml.append("</and>\n</struct>\n</featureModel>\n").toString();
    }

    /**
     * An ESG-Fx in the mxGraph format with one vertex for each label, in a
     * line from the pseudo start to the pseudo end. A label is written as in a
     * Test Suite Designer file: {@code event/Feature} or {@code event/!Feature}.
     */
    public static String esgFxOf(String... labels) {
        List<String> names = new ArrayList<>();
        names.add("[");
        names.addAll(List.of(labels));
        names.add("]");

        StringBuilder cells = new StringBuilder("<mxCell id=\"0\"/><mxCell id=\"1\" parent=\"0\"/>");
        for (int i = 0; i < names.size(); i++) {
            cells.append("<mxCell id=\"").append(i + 2).append("\" parent=\"1\" style=\"fontSize=15\" vertex=\"1\">")
                    .append("<de.upb.adt.tsd.EventNode as=\"value\" code=\"\" description=\"\" name=\"")
                    .append(names.get(i).replace("&", "&amp;").replace("\"", "&quot;")).append("\"/>")
                    .append("<mxGeometry as=\"geometry\" height=\"30.0\" width=\"80.0\" x=\"").append(i * 120)
                    .append(".0\" y=\"0.0\"/></mxCell>");
        }
        for (int i = 0; i < names.size() - 1; i++) {
            cells.append("<mxCell edge=\"1\" id=\"").append(names.size() + i + 2).append("\" parent=\"1\" source=\"")
                    .append(i + 2).append("\" style=\"fontSize=15\" target=\"").append(i + 3).append("\" value=\"\">")
                    .append("<mxGeometry as=\"geometry\" relative=\"1\"/></mxCell>");
        }
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><mxGraphModel><root>" + cells + "</root></mxGraphModel>";
    }
}
