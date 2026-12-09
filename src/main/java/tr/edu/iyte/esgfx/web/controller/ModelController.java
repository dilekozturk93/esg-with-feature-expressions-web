package tr.edu.iyte.esgfx.web.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import tr.edu.iyte.esgfx.api.LoadedSplModel;
import tr.edu.iyte.esgfx.web.service.EsgFxModelLoader;
import tr.edu.iyte.esgfx.web.service.ModelSource;
import tr.edu.iyte.esgfx.web.service.UvlConverter;

/**
 * Loads an uploaded or drawn model. The answer has the same shape as that of
 * a built-in model, so the page draws either one the same way; only the label
 * mapping is absent, since an uploaded feature model names its own features.
 */
@RestController
@RequestMapping("/api/model")
public class ModelController {

    private final EsgFxModelLoader loader;
    private final ModelPayloads payloads;
    private final ModelLoadRunner runner;
    private final UvlConverter uvlConverter;

    public ModelController(EsgFxModelLoader loader, ModelPayloads payloads, ModelLoadRunner runner,
            UvlConverter uvlConverter) {
        this.loader = loader;
        this.payloads = payloads;
        this.runner = runner;
        this.uvlConverter = uvlConverter;
    }

    @PostMapping
    public ResponseEntity<?> load(@RequestBody UploadRequest request) {
        return runner.respond(() -> {
            // A feature model may come as UVL. It is translated once, here, and
            // the page is handed the FeatureIDE XML: that is what the editor
            // reads the tree and the constraints from, and what it sends back.
            UvlConverter.Translation read = loader.read(request.featureModelXml());
            String featureModelXml = read.featureIdeXml();
            LoadedSplModel model = loader.loadFromContent(featureModelXml, request.esgFxXml());

            Map<String, Object> payload = payloads.describe(ModelSource.UPLOADED, model, featureModelXml);
            // What a UVL model lost or had rewritten in translation; empty for XML.
            List<String> importNotes = read.notes();
            payload.put("importNotes", importNotes);
            return payload;
        });
    }

    /** The feature model, given as FeatureIDE XML, in the Universal Variability Language. */
    @PostMapping("/uvl")
    public ResponseEntity<?> toUvl(@RequestBody UvlRequest request) {
        return runner.respond(() -> {
            String featureModelXml = loader.asFeatureIdeXml(request.featureModelXml());
            return Map.of("uvl", uvlConverter.toUvl(featureModelXml));
        }, "Writing the feature model as UVL", ModelLoadRunner.SHORT_TIMEOUT_SECONDS);
    }

    /** {@code featureModelXml} may hold FeatureIDE XML or UVL; see {@link ModelSource}. */
    public record UploadRequest(String featureModelXml, String esgFxXml) {
    }

    public record UvlRequest(String featureModelXml) {
    }
}
