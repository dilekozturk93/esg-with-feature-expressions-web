package tr.edu.iyte.esgfx.web.controller;

import java.util.Locale;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import tr.edu.iyte.esgfx.web.service.EsgFxModelLoader;

/** Serves the built-in models. */
@RestController
@RequestMapping("/api/example")
public class ExampleController {

    /** URL segment to the short name the engine's file naming uses. */
    private static final Map<String, String> SHORT_NAMES = Map.of(
            "svm", "SVM",
            "em", "eM",
            "el", "El");

    private final EsgFxModelLoader loader;
    private final ModelPayloads payloads;
    private final ModelLoadRunner runner;

    public ExampleController(EsgFxModelLoader loader, ModelPayloads payloads, ModelLoadRunner runner) {
        this.loader = loader;
        this.payloads = payloads;
        this.runner = runner;
    }

    @GetMapping("/{name}")
    public ResponseEntity<?> example(@PathVariable String name) {
        String shortName = SHORT_NAMES.get(name.toLowerCase(Locale.ROOT));
        if (shortName == null) {
            return ApiErrors.badRequest("Unknown example: " + name);
        }
        return runner.respond(() -> payloads.describe(shortName, loader.load(shortName),
                loader.featureModelXmlOf(shortName)));
    }
}
