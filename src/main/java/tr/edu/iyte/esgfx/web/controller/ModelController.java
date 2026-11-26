package tr.edu.iyte.esgfx.web.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import tr.edu.iyte.esgfx.api.LoadedSplModel;
import tr.edu.iyte.esgfx.web.service.AllProductsTestGenerator;
import tr.edu.iyte.esgfx.web.service.EsgFxJsonExporter;
import tr.edu.iyte.esgfx.web.service.EsgFxModelLoader;
import tr.edu.iyte.esgfx.web.service.SampledProductsTestGenerator;
import tr.edu.iyte.esgfx.web.service.SamplerCatalog;
import tr.edu.iyte.esgfx.web.service.InvalidModelException;
import tr.edu.iyte.esgfx.web.service.ProductCounts;

/**
 * Renders an uploaded model. The response has the same shape as a preloaded
 * example so the page draws either one the same way; only the label mapping is
 * absent, since an uploaded feature model names its own features.
 */
@RestController
@RequestMapping("/api/model")
public class ModelController {

    private final EsgFxModelLoader loader;
    private final EsgFxJsonExporter exporter;
    private final SamplerCatalog samplers;
    private final ProductCounts productCounts;

    public ModelController(EsgFxModelLoader loader, EsgFxJsonExporter exporter, SamplerCatalog samplers,
            ProductCounts productCounts) {
        this.loader = loader;
        this.exporter = exporter;
        this.samplers = samplers;
        this.productCounts = productCounts;
    }

    @PostMapping
    public ResponseEntity<?> load(@RequestBody UploadRequest request) throws Exception {
        LoadedSplModel model;
        try {
            model = loader.loadFromContent(request.featureModelXml(), request.esgFxXml());
        } catch (InvalidModelException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }

        Map<String, Object> payload = exporter.export("Uploaded", model, request.featureModelXml());
        // Exact where the server has a model counter. Without one the products
        // are walked, and a very large line would take minutes and stall the
        // request, so the walk is bounded and the count shown as "N+".
        // The text form is there because a count can exceed what a JSON number
        // keeps exactly once the page has parsed it.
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

    public record UploadRequest(String featureModelXml, String esgFxXml) {
    }
}
