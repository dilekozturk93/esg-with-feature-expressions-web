package tr.edu.iyte.esgfx.web.controller;

import java.util.Map;

import org.springframework.stereotype.Component;

import tr.edu.iyte.esgfx.api.LoadedSplModel;
import tr.edu.iyte.esgfx.web.service.AllProductsTestGenerator;
import tr.edu.iyte.esgfx.web.service.EsgFxJsonExporter;
import tr.edu.iyte.esgfx.web.service.ProductCounts;
import tr.edu.iyte.esgfx.web.service.SampledProductsTestGenerator;
import tr.edu.iyte.esgfx.web.service.SamplerCatalog;

/**
 * What the page is told about a loaded model, the same for a built-in model
 * and for an uploaded or drawn one: the two graphs, the feature model file,
 * the number of products, and what this server can do with the model.
 */
@Component
class ModelPayloads {

    private final EsgFxJsonExporter exporter;
    private final SamplerCatalog samplers;
    private final ProductCounts productCounts;

    ModelPayloads(EsgFxJsonExporter exporter, SamplerCatalog samplers, ProductCounts productCounts) {
        this.exporter = exporter;
        this.samplers = samplers;
        this.productCounts = productCounts;
    }

    /**
     * @param name the short name of a built-in model, or the label of an uploaded one
     * @param featureModelXml the feature model in the FeatureIDE format; the
     *        editor needs it to carry cross-tree constraints across a round
     *        trip, since they are not part of the drawn tree
     */
    Map<String, Object> describe(String name, LoadedSplModel model, String featureModelXml) throws Exception {
        Map<String, Object> payload = exporter.export(name, model, featureModelXml);
        payload.put("featureModelXml", featureModelXml);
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
        return payload;
    }
}
