package tr.edu.iyte.esgfx.web.controller;

import java.util.Locale;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import tr.edu.iyte.esgfx.api.LoadedSplModel;
import tr.edu.iyte.esgfx.web.service.AllProductsTestGenerator;
import tr.edu.iyte.esgfx.web.service.EsgFxJsonExporter;
import tr.edu.iyte.esgfx.web.service.EsgFxModelLoader;
import tr.edu.iyte.esgfx.web.service.ProductCounts;
import tr.edu.iyte.esgfx.web.service.SampledProductsTestGenerator;
import tr.edu.iyte.esgfx.web.service.SamplerCatalog;

@RestController
@RequestMapping("/api/example")
public class ExampleController {

    /** URL segment to the short name the engine's file naming uses. */
    private static final Map<String, String> SHORT_NAMES = Map.of(
            "svm", "SVM",
            "em", "eM",
            "el", "El");

    private final EsgFxModelLoader loader;
    private final EsgFxJsonExporter exporter;
    private final SamplerCatalog samplers;
    private final ProductCounts productCounts;

    public ExampleController(EsgFxModelLoader loader, EsgFxJsonExporter exporter, SamplerCatalog samplers,
            ProductCounts productCounts) {
        this.loader = loader;
        this.exporter = exporter;
        this.samplers = samplers;
        this.productCounts = productCounts;
    }

    @GetMapping("/{name}")
    public ResponseEntity<?> example(@PathVariable String name) throws Exception {
        String shortName = SHORT_NAMES.get(name.toLowerCase(Locale.ROOT));
        if (shortName == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Unknown example: " + name));
        }

        LoadedSplModel model = loader.load(shortName);
        Map<String, Object> payload = exporter.export(shortName, model, loader.featureModelXmlOf(shortName));
        // The editor needs the source to carry cross-tree constraints across a
        // round trip; they live in <constraints>, which the graph export omits.
        payload.put("featureModelXml", loader.featureModelXmlOf(shortName));
        // Exact where the server has a model counter; otherwise walked up to
        // a bound and shown as "N+" past it. See ModelController.
        ProductCounts.Count count = productCounts.forDisplay(model);
        payload.put("configurationCount", count.count());
        payload.put("configurationCountText", count.count().toString());
        payload.put("configurationCountCapped", count.capped());
        payload.put("ganakAvailable", productCounts.isGanakAvailable());
        payload.put("allProductsAllowed", AllProductsTestGenerator.isAllProductsAllowed(model));
        payload.put("allProductsBlockedReason", AllProductsTestGenerator.blockReason(model));
        payload.put("maxSampleSize", SampledProductsTestGenerator.MAX_SAMPLE_SIZE);
        payload.put("uniGenAvailable", samplers.isUniGenAvailable());

        return ResponseEntity.ok(payload);
    }
}
