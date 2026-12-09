package tr.edu.iyte.esgfx.web.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import tr.edu.iyte.esgfx.api.LoadedSplModel;
import tr.edu.iyte.esgfx.api.SamplerUnavailableException;
import tr.edu.iyte.esgfx.web.TestModels;

/**
 * The limits of the generation modes: 25 features for a run over every
 * product, 400 products for a sample, and 5,000 products for a count taken
 * without a model counter.
 */
class GenerationLimitsTest {

    private static final List<String> NOT_INSTALLED = List.of("this-command-is-not-installed");

    private final EsgFxModelLoader loader = new EsgFxModelLoader(new UvlConverter());
    private final SplModelResolver resolver = new SplModelResolver(loader);
    private final ProductCounts productCounts = new ProductCounts(NOT_INSTALLED);
    private final SamplerCatalog samplers = new SamplerCatalog(NOT_INSTALLED, productCounts);

    private static ModelSource bundled(String shortName) {
        return new ModelSource(shortName, null, null);
    }

    private static ModelSource tesla() {
        return new ModelSource(null, TestModels.caseFile("Tesla/configs/model.xml"),
                TestModels.caseFile("Tesla/Te_ESGFx.mxe"));
    }

    // ---------------------------------------------- every product: 25 features

    @Test
    void theLimitOfARunOverEveryProductIs25Features() {
        assertThat(AllProductsTestGenerator.MAX_FEATURES).isEqualTo(25);
    }

    @Test
    void aModelWithinTheLimitMayRunOverEveryProduct() {
        for (String shortName : List.of("SVM", "eM", "El")) {
            LoadedSplModel model = loader.load(shortName);
            assertThat(AllProductsTestGenerator.isAllProductsAllowed(model)).as(shortName).isTrue();
            assertThat(AllProductsTestGenerator.blockReason(model)).as(shortName).isNull();
        }

        // The Student Attendance System: 21 features that label an event.
        LoadedSplModel sas = loader.loadFromContent(
                TestModels.caseFile("StudentAttendanceSystem/configs/model.xml"),
                TestModels.caseFile("StudentAttendanceSystem/SAS_ESGFx.mxe"));
        assertThat(sas.getFeatureExpressionMap()).hasSize(21);
        assertThat(AllProductsTestGenerator.isAllProductsAllowed(sas)).isTrue();
    }

    @Test
    void aModelAboveTheLimitIsRefusedWithItsCountAndTheLimit() {
        LoadedSplModel model = resolver.resolve(tesla());

        assertThat(AllProductsTestGenerator.isAllProductsAllowed(model)).isFalse();
        assertThat(AllProductsTestGenerator.blockReason(model))
                .startsWith("This feature model has 54 features, above the 25 that all-products allows");

        assertThatThrownBy(() -> new AllProductsTestGenerator(resolver).generate(tesla(), 2))
                .isInstanceOfSatisfying(TooManyFeaturesException.class, refused -> {
                    assertThat(refused.getFeatureCount()).isEqualTo(54);
                    assertThat(refused.getLimit()).isEqualTo(25);
                });
    }

    @Test
    void everyProductOfABundledModelIsGeneratedAtFullCoverage() throws Exception {
        List<TestGenerationResult> products = new AllProductsTestGenerator(resolver).generate(bundled("El"), 2);

        assertThat(products).hasSize(42);
        assertThat(products).allSatisfy(product -> assertThat(product.coveragePercentage()).isEqualTo(100.0));
    }

    // ------------------------------------------------------ sample: 400 products

    @Test
    void theLimitOfASampleIs400Products() {
        assertThat(SampledProductsTestGenerator.MAX_SAMPLE_SIZE).isEqualTo(400);
    }

    @Test
    void aSampleSizeOutsideOneTo400IsRefused() {
        SampledProductsTestGenerator generator = new SampledProductsTestGenerator(resolver, samplers);

        assertThatThrownBy(() -> generator.generate(bundled("El"), 401, 42L, SamplerCatalog.ENUMERATION, 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("sampleSize must be in [1, 400], got 401");
        assertThatThrownBy(() -> generator.generate(bundled("El"), 0, 42L, SamplerCatalog.ENUMERATION, 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("sampleSize must be in [1, 400], got 0");
    }

    @Test
    void aSampleOf400IsAcceptedAndGivesAtMostTheProductsThereAre() throws Exception {
        SampledProductsTestGenerator generator = new SampledProductsTestGenerator(resolver, samplers);

        List<TestGenerationResult> products = generator.generate(bundled("SVM"), 400, 42L,
                SamplerCatalog.ENUMERATION, 2);

        assertThat(products).hasSize(12);
    }

    @Test
    void theSameSeedDrawsTheSameSampleByEnumeration() throws Exception {
        SampledProductsTestGenerator generator = new SampledProductsTestGenerator(resolver, samplers);

        List<TestGenerationResult> first = generator.generate(bundled("El"), 4, 42L, SamplerCatalog.ENUMERATION, 2);
        List<TestGenerationResult> second = generator.generate(bundled("El"), 4, 42L, SamplerCatalog.ENUMERATION, 2);

        // The products the smoke test and the test plan (case E4) expect.
        assertThat(first).extracting(TestGenerationResult::productId).containsExactly(7, 9, 34, 39);
        assertThat(second).extracting(TestGenerationResult::featureSelection)
                .isEqualTo(first.stream().map(TestGenerationResult::featureSelection).toList());
        assertThat(first).allSatisfy(product -> assertThat(product.coveragePercentage()).isEqualTo(100.0));
    }

    @Test
    void aSamplerThatIsNotInstalledOrNotKnownIsRefused() {
        SampledProductsTestGenerator generator = new SampledProductsTestGenerator(resolver, samplers);

        assertThat(samplers.isUniGenAvailable()).isFalse();
        assertThatThrownBy(() -> generator.generate(bundled("El"), 4, 42L, SamplerCatalog.UNIGEN, 2))
                .isInstanceOf(SamplerUnavailableException.class)
                .hasMessageStartingWith("UniGen is not available on this server.");
        assertThatThrownBy(() -> generator.generate(bundled("El"), 4, 42L, "no-such-sampler", 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown sampler: no-such-sampler");
    }

    // ------------------------------------------------- a list of products

    @Test
    void aListOfProductsIsBoundLikeASampleAndEveryProductNeedsASelection() {
        MultiProductTestGenerator generator = new MultiProductTestGenerator(resolver);
        assertThat(MultiProductTestGenerator.MAX_PRODUCTS).isEqualTo(400);

        List<java.util.Map<String, Boolean>> tooMany = java.util.Collections.nCopies(401, java.util.Map.of("s", true));
        assertThatThrownBy(() -> generator.generate(bundled("SVM"), tooMany, 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("At most 400 product configurations can be given, got 401");

        List<java.util.Map<String, Boolean>> withAGap = new java.util.ArrayList<>();
        withAGap.add(java.util.Map.of("s", true));
        withAGap.add(null);
        assertThatThrownBy(() -> generator.generate(bundled("SVM"), withAGap, 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Product 2 has no feature selection");
        assertThatThrownBy(() -> generator.generate(bundled("SVM"), List.of(), 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("At least one product configuration is required");
    }

    // ------------------------------------------------------- coverage criterion

    @Test
    void aCoverageLengthOutsideOneToFourIsRefusedInEveryMode() {
        assertThatThrownBy(() -> new AllProductsTestGenerator(resolver).generate(bundled("SVM"), 5))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("coverageLength must be in [1, 4], got 5");
        assertThatThrownBy(() -> new SampledProductsTestGenerator(resolver, samplers)
                .generate(bundled("SVM"), 2, 42L, SamplerCatalog.ENUMERATION, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("coverageLength must be in [1, 4], got 0");
    }

    // ------------------------------------------- the count without a counter

    @Test
    void withoutAModelCounterTheBundledModelsAreCountedExactly() throws Exception {
        assertThat(productCounts.isGanakAvailable()).isFalse();

        assertThat(productCounts.forDisplay(loader.load("SVM"))).isEqualTo(count(12, false));
        assertThat(productCounts.forDisplay(loader.load("eM"))).isEqualTo(count(24, false));
        assertThat(productCounts.forDisplay(loader.load("El"))).isEqualTo(count(42, false));
    }

    @Test
    void withoutAModelCounterALargeModelIsCountedUpTo5000() throws Exception {
        assertThat(ProductCounts.DISPLAY_CAP).isEqualTo(5000);

        // The Tesla web configurator has 428,544 products; the walk stops at the cap.
        assertThat(productCounts.forDisplay(resolver.resolve(tesla()))).isEqualTo(count(5000, true));
    }

    private static ProductCounts.Count count(long count, boolean capped) {
        return new ProductCounts.Count(java.math.BigInteger.valueOf(count), capped);
    }
}
