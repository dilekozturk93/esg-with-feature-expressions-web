package tr.edu.iyte.esgfx.web.controller;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.ObjectMapper;

import tr.edu.iyte.esgfx.web.TestModels;

/**
 * What the page is answered over HTTP: a refusal is a 400 with a message in
 * {@code error}, never a server error, and a loaded model carries the limits
 * the page shows.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApiAnswersTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private ResultActions postJson(String url, Map<String, Object> body) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private static Map<String, Object> upload(String featureModel, String esgFx) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("featureModelXml", featureModel);
        body.put("esgFxXml", esgFx);
        return body;
    }

    private static Map<String, Object> with(Map<String, Object> body, String key, Object value) {
        Map<String, Object> extended = new LinkedHashMap<>(body);
        extended.put(key, value);
        return extended;
    }

    // ----------------------------------------------------------- the models

    @Test
    void theBundledModelsHaveTheirProductsAndLimits() throws Exception {
        int[] products = {12, 24, 42};
        String[] names = {"svm", "em", "el"};
        for (int i = 0; i < names.length; i++) {
            mvc.perform(get("/api/example/" + names[i]))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.configurationCount", is(products[i])))
                    .andExpect(jsonPath("$.configurationCountCapped", is(false)))
                    .andExpect(jsonPath("$.allProductsAllowed", is(true)))
                    .andExpect(jsonPath("$.maxSampleSize", is(400)));
        }
        mvc.perform(get("/api/example/unknown"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("Unknown example: unknown")));
    }

    @Test
    void anUploadedModelIsAnsweredLikeABundledOne() throws Exception {
        postJson("/api/model", upload(TestModels.testInput("OrRoot.xml"), TestModels.testInput("OrRoot_ESGFx.mxe")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configurationCount", is(7)))
                .andExpect(jsonPath("$.allProductsAllowed", is(true)))
                .andExpect(jsonPath("$.maxSampleSize", is(400)))
                .andExpect(jsonPath("$.importNotes", hasSize(0)));
    }

    @Test
    void aUvlModelIsReturnedAsFeatureIdeXmlWithItsNotes() throws Exception {
        postJson("/api/model", upload("features\n\tApp\n\t\toptional\n\t\t\tSync {Price 3}\n",
                TestModels.esgFxOf("open/App", "sync/Sync")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.featureModelXml", startsWith("<?xml")))
                .andExpect(jsonPath("$.importNotes[0]",
                        startsWith("Attributes other than abstract are not used and were left out: Price of Sync.")));
    }

    // ---------------------------------------------------------- the refusals

    @Test
    void filesThatDoNotAgreeAreRefusedWhenImportedAndWhenGeneratedFrom() throws Exception {
        Map<String, Object> pair = upload(TestModels.testInput("OrRoot.xml"),
                TestModels.testInput("OrRoot_ESGFx_unknownFeature.mxe"));
        String message = "The feature model and the ESG-Fx do not agree: the ESG-Fx names a feature that is "
                + "not in the feature model: Vidoe (event play video).";

        postJson("/api/model", pair)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", startsWith(message)));
        postJson("/api/generate/all", with(pair, "coverageLength", 2))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", startsWith(message)));
        postJson("/api/generate/sampled", with(with(pair, "coverageLength", 2), "sampleSize", 2))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", startsWith(message)));
        postJson("/api/config/validate", with(pair, "featureSelection", Map.of()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", startsWith(message)));
    }

    @Test
    void aFileWithADocumentTypeOrOfTheWrongKindIsABadRequest() throws Exception {
        String esgFx = TestModels.testInput("OrRoot_ESGFx.mxe");

        postJson("/api/model", upload(TestModels.testInput("Doctype.xml"), esgFx))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", startsWith("Feature model must not declare a document type")));
        postJson("/api/model", upload(TestModels.testInput("NotAModel.xml"), esgFx))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", startsWith("Feature model file is not a FeatureIDE feature model")));
        postJson("/api/model", upload("", esgFx))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("Feature model file is missing or empty.")));
        postJson("/api/model", upload(TestModels.testInput("CoffeeMachine_typed.uvl"),
                TestModels.testInput("CoffeeMachine_ESGFx.mxe")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error",
                        is("The feature \"CupSize\" has the type INT. Only Boolean features are supported.")));
    }

    @Test
    void aRunOverEveryProductOfAModelAbove25FeaturesIsRefusedWithTheCountAndTheLimit() throws Exception {
        Map<String, Object> tesla = upload(TestModels.caseFile("Tesla/configs/model.xml"),
                TestModels.caseFile("Tesla/Te_ESGFx.mxe"));

        postJson("/api/generate/all", with(tesla, "coverageLength", 2))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", startsWith("This feature model has 54 features, above the 25")))
                .andExpect(jsonPath("$.featureCount", is(54)))
                .andExpect(jsonPath("$.limit", is(25)));
    }

    @Test
    void aSampleAbove400AndASamplerThatIsNotInstalledAreRefused() throws Exception {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("splName", "El");
        request.put("coverageLength", 2);
        request.put("seed", 42);
        request.put("sampler", "enumeration");

        postJson("/api/generate/sampled", with(request, "sampleSize", 401))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("sampleSize must be in [1, 400], got 401")));
        postJson("/api/generate/sampled", with(with(request, "sampleSize", 4), "sampler", "unigen"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", startsWith("UniGen is not available on this server.")));
    }

    @Test
    void aRequestThatCannotBeReadOrCarriesAGapIsABadRequestWithAMessage() throws Exception {
        mvc.perform(post("/api/model").contentType(MediaType.APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", startsWith("The request could not be read")));

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("splName", "SVM");
        request.put("coverageLength", 2);
        request.put("products", java.util.Arrays.asList(Map.of("s", true), null));
        postJson("/api/generate/multi", request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("Product 2 has no feature selection")));

        // A constraint element without its operand, in a model to be written as UVL.
        postJson("/api/model/uvl", Map.of("featureModelXml", "<featureModel><struct><and name=\"A\">"
                + "<feature name=\"B\"/></and></struct><constraints><rule><not/></rule></constraints>"
                + "</featureModel>"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", startsWith("The constraint element <not> has 0 operands")));
    }

    @Test
    void aRequestLargerThanAnyThePageSendsIsRefusedBeforeItIsRead() throws Exception {
        String body = "{\"featureModelXml\":\"" + "x".repeat(8 * 1024 * 1024) + "\"}";

        mvc.perform(post("/api/model").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.error", startsWith("The request is larger than the 8 MB")));
    }

    // -------------------------------------------------------- the generation

    @Test
    void aProductThatIsNotValidIsRefusedAndAValidOneIsCoveredInFull() throws Exception {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("splName", "SVM");
        request.put("coverageLength", 1);

        postJson("/api/generate", with(request, "featureSelection", Map.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.valid", is(false)));

        // Soda for payment: the reference product of the test plan (case C1).
        postJson("/api/generate", with(request, "featureSelection", Map.of("s", true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coveragePercentage", is(100.0)))
                .andExpect(jsonPath("$.testSequences[0]", hasSize(7)))
                .andExpect(jsonPath("$.eventSequences[0]", hasSize(7)))
                .andExpect(jsonPath("$.eventSequences[0][0]", is("pay")));
    }

    @Test
    void aSampleIsAnsweredWithItsProductsAndTheTimeOfTheRun() throws Exception {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("splName", "El");
        request.put("coverageLength", 2);
        request.put("sampleSize", 4);
        request.put("seed", 42);
        request.put("sampler", "enumeration");

        postJson("/api/generate/sampled", request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products", hasSize(4)))
                .andExpect(jsonPath("$.products[*].coveragePercentage", everyItem(is(100.0))))
                .andExpect(jsonPath("$.totalTimeMs").isNumber());
    }
}
