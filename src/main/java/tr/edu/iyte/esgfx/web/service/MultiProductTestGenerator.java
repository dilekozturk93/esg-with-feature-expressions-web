package tr.edu.iyte.esgfx.web.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import tr.edu.iyte.esgfx.api.LoadedSplModel;
import tr.edu.iyte.esgfx.api.MultiProductTestGenerationAPI;
import tr.edu.iyte.esgfx.api.SingleProductTestResult;

/**
 * Generates tests for an explicit set of product configurations by delegating
 * to the engine's {@code MultiProductTestGenerationAPI}.
 */
@Service
public class MultiProductTestGenerator {

    /** As many products as a sample may have; the run is answered in one response. */
    public static final int MAX_PRODUCTS = SampledProductsTestGenerator.MAX_SAMPLE_SIZE;

    private final SplModelResolver resolver;

    public MultiProductTestGenerator(SplModelResolver resolver) {
        this.resolver = resolver;
    }

    public List<TestGenerationResult> generate(ModelSource source,
            List<Map<String, Boolean>> requestedSelections, int coverageLength) throws Exception {

        CoverageLength.require(coverageLength);
        if (requestedSelections == null || requestedSelections.isEmpty()) {
            throw new IllegalArgumentException("At least one product configuration is required");
        }
        if (requestedSelections.size() > MAX_PRODUCTS) {
            throw new IllegalArgumentException("At most " + MAX_PRODUCTS
                    + " product configurations can be given, got " + requestedSelections.size());
        }
        for (int i = 0; i < requestedSelections.size(); i++) {
            if (requestedSelections.get(i) == null) {
                throw new IllegalArgumentException("Product " + (i + 1) + " has no feature selection");
            }
        }

        LoadedSplModel model = resolver.resolve(source);

        List<Map<String, Boolean>> selections = new ArrayList<>(requestedSelections.size());
        for (Map<String, Boolean> requested : requestedSelections) {
            selections.add(FeatureSelectionMapper.completeSelection(
                    model.getFeatureExpressionMap(), requested));
        }

        List<SingleProductTestResult> results =
                MultiProductTestGenerationAPI.generateForProducts(model, selections, coverageLength);

        List<TestGenerationResult> converted = new ArrayList<>(results.size());
        for (SingleProductTestResult result : results) {
            converted.add(TestGenerationResult.from(source.displayName(), result));
        }
        return converted;
    }
}
