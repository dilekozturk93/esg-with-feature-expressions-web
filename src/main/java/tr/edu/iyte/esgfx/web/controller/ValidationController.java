package tr.edu.iyte.esgfx.web.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import tr.edu.iyte.esgfx.api.ValidationResult;
import tr.edu.iyte.esgfx.web.service.ConfigurationValidator;
import tr.edu.iyte.esgfx.web.service.ModelSource;

/** Checks a product configuration against the feature model, as it is being selected. */
@RestController
@RequestMapping("/api/config")
public class ValidationController {

    private final ConfigurationValidator configurationValidator;
    private final ModelLoadRunner runner;

    public ValidationController(ConfigurationValidator configurationValidator, ModelLoadRunner runner) {
        this.configurationValidator = configurationValidator;
        this.runner = runner;
    }

    @PostMapping("/validate")
    public ResponseEntity<?> validate(@RequestBody ValidateRequest request) {
        Map<String, Boolean> featureSelection =
                request.featureSelection() == null ? Map.of() : request.featureSelection();
        return runner.respond(() -> {
            ValidationResult result = configurationValidator.validate(request.toModelSource(), featureSelection);
            return Map.of("valid", result.isValid(), "errors", result.getErrors());
        }, "Checking the configuration", ModelLoadRunner.SHORT_TIMEOUT_SECONDS);
    }

    /** Either {@code splName} names a bundled example, or the two model files are supplied inline. */
    public record ValidateRequest(String splName, String featureModelXml, String esgFxXml,
            Map<String, Boolean> featureSelection) {

        ModelSource toModelSource() {
            return new ModelSource(splName, featureModelXml, esgFxXml);
        }
    }
}
