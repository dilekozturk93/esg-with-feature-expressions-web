package tr.edu.iyte.esgfx.web.controller;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import tr.edu.iyte.esgfx.api.InvalidConfigurationException;
import tr.edu.iyte.esgfx.api.SamplerUnavailableException;
import tr.edu.iyte.esgfx.web.service.AllProductsTestGenerator;
import tr.edu.iyte.esgfx.web.service.InvalidModelException;
import tr.edu.iyte.esgfx.web.service.ModelSource;
import tr.edu.iyte.esgfx.web.service.MultiProductTestGenerator;
import tr.edu.iyte.esgfx.web.service.SampledProductsTestGenerator;
import tr.edu.iyte.esgfx.web.service.SingleProductTestGenerator;
import tr.edu.iyte.esgfx.web.service.TestGenerationResult;
import tr.edu.iyte.esgfx.web.service.TooManyConfigurationsException;

@RestController
@RequestMapping("/api/generate")
public class GenerationController {

    private static final long GENERATION_TIMEOUT_SECONDS = 60;

    /** Every product of a bundled example takes far longer than one. */
    private static final long ALL_PRODUCTS_TIMEOUT_SECONDS = 300;

    private static final int DEFAULT_PRODUCT_ID = 1;

    private final SingleProductTestGenerator generator;
    private final MultiProductTestGenerator multiProductGenerator;
    private final AllProductsTestGenerator allProductsGenerator;
    private final SampledProductsTestGenerator sampledProductsGenerator;
    private final GenerationRunner runner;

    public GenerationController(SingleProductTestGenerator generator,
            MultiProductTestGenerator multiProductGenerator,
            AllProductsTestGenerator allProductsGenerator,
            SampledProductsTestGenerator sampledProductsGenerator,
            GenerationRunner runner) {
        this.generator = generator;
        this.multiProductGenerator = multiProductGenerator;
        this.allProductsGenerator = allProductsGenerator;
        this.sampledProductsGenerator = sampledProductsGenerator;
        this.runner = runner;
    }

    @PostMapping
    public ResponseEntity<?> generate(@RequestBody GenerateRequest request) {
        Map<String, Boolean> featureSelection =
                request.featureSelection() == null ? Map.of() : request.featureSelection();
        int productId = request.productId() == null ? DEFAULT_PRODUCT_ID : request.productId();

        return respond(() -> generator.generate(request.toModelSource(), featureSelection, productId,
                request.coverageLength()), GENERATION_TIMEOUT_SECONDS);
    }

    @PostMapping("/multi")
    public ResponseEntity<?> generateMulti(@RequestBody GenerateMultiRequest request) {
        List<Map<String, Boolean>> selections =
                request.products() == null ? List.of() : request.products();

        return respond(() -> {
            long start = System.nanoTime();
            List<TestGenerationResult> results = multiProductGenerator.generate(request.toModelSource(), selections, request.coverageLength());
            return new TimedResults(results, (System.nanoTime() - start) / 1_000_000).body();
        }, ALL_PRODUCTS_TIMEOUT_SECONDS);
    }

    @PostMapping("/sampled")
    public ResponseEntity<?> generateSampled(@RequestBody GenerateSampledRequest request) {
        return respond(() -> {
            long start = System.nanoTime();
            List<TestGenerationResult> results = sampledProductsGenerator.generate(request.toModelSource(), request.sampleSize(),
                    request.seed(), request.sampler(), request.coverageLength());
            return new TimedResults(results, (System.nanoTime() - start) / 1_000_000).body();
        }, ALL_PRODUCTS_TIMEOUT_SECONDS);
    }

    @PostMapping("/all")
    public ResponseEntity<?> generateAll(@RequestBody GenerateAllRequest request) {
        return respond(() -> {
            long start = System.nanoTime();
            List<TestGenerationResult> results = allProductsGenerator.generate(request.toModelSource(), request.coverageLength());
            return new TimedResults(results, (System.nanoTime() - start) / 1_000_000).body();
        }, ALL_PRODUCTS_TIMEOUT_SECONDS);
    }

    /**
     * Runs one generation under its time limit and turns the outcome into a
     * response. Each failure below can only come from the modes that raise it,
     * so one mapping serves all four endpoints.
     */
    private ResponseEntity<?> respond(Callable<?> work, long timeoutSeconds) {
        try {
            return ResponseEntity.ok(runner.run(work, timeoutSeconds));
        } catch (TimeoutException ex) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "Generation timed out after " + timeoutSeconds + " seconds"));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "Generation was interrupted"));
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof InvalidConfigurationException invalid) {
                return ResponseEntity.badRequest()
                        .body(Map.of("valid", false, "errors", invalid.getErrors()));
            }
            if (cause instanceof TooManyConfigurationsException tooMany) {
                return ResponseEntity.badRequest().body(Map.of(
                        "error", tooMany.getMessage(),
                        "configurationCount", tooMany.getConfigurationCount(),
                        "limit", tooMany.getLimit()));
            }
            if (cause instanceof SamplerUnavailableException
                    || cause instanceof InvalidModelException
                    || cause instanceof IllegalArgumentException) {
                return ResponseEntity.badRequest().body(Map.of("error", cause.getMessage()));
            }
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(cause);
        }
    }

    /**
     * The products of a multi-product run with the wall-clock time of the whole
     * run: loading the model, drawing the sample or enumerating, and generating
     * every product's suite. Each product's own generation time is only its
     * part, so on its own it does not say what the run cost.
     */
    private record TimedResults(List<TestGenerationResult> products, long totalTimeMs) {
        Map<String, Object> body() {
            return Map.of("products", products, "totalTimeMs", totalTimeMs);
        }
    }

    /**
     * {@code featureSelection} maps engine-level feature names to truth values.
     * {@code productId} is optional and only labels the result, so that a
     * multi-product UI can match responses to the products the user ordered.
     */
    public record GenerateRequest(String splName, String featureModelXml, String esgFxXml,
            Map<String, Boolean> featureSelection, int coverageLength, Integer productId) {

        ModelSource toModelSource() {
            return new ModelSource(splName, featureModelXml, esgFxXml);
        }
    }

    /** {@code products} is ordered; results come back numbered by that order. */
    public record GenerateMultiRequest(String splName, String featureModelXml, String esgFxXml,
            List<Map<String, Boolean>> products, int coverageLength) {

        ModelSource toModelSource() {
            return new ModelSource(splName, featureModelXml, esgFxXml);
        }
    }

    /** {@code seed} is optional; omitting it uses the engine's default so runs repeat. */
    public record GenerateSampledRequest(String splName, String featureModelXml, String esgFxXml,
            int sampleSize, Long seed, String sampler, int coverageLength) {

        ModelSource toModelSource() {
            return new ModelSource(splName, featureModelXml, esgFxXml);
        }
    }

    public record GenerateAllRequest(String splName, String featureModelXml, String esgFxXml,
            int coverageLength) {

        ModelSource toModelSource() {
            return new ModelSource(splName, featureModelXml, esgFxXml);
        }
    }
}
