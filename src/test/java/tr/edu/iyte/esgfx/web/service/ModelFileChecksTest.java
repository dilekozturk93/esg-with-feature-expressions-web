package tr.edu.iyte.esgfx.web.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import tr.edu.iyte.esgfx.api.LoadedSplModel;
import tr.edu.iyte.esgfx.web.TestModels;

/**
 * The checks an uploaded pair of model files passes before it reaches the
 * engine: each refusal is an {@link InvalidModelException} whose message says
 * what is wrong with which file.
 */
class ModelFileChecksTest {

    private final EsgFxModelLoader loader = new EsgFxModelLoader(new UvlConverter());

    private static final String FEATURE_MODEL = TestModels.testInput("OrRoot.xml");
    private static final String ESG_FX = TestModels.testInput("OrRoot_ESGFx.mxe");

    @Test
    void aPairThatAgreesIsLoaded() {
        LoadedSplModel model = loader.loadFromContent(FEATURE_MODEL, ESG_FX);

        assertThat(model.getFeatureExpressionMap()).containsOnlyKeys("Audio", "Video", "Text");
        // Three events and the two pseudo vertices.
        assertThat(model.getEsgFx().getVertexList()).hasSize(5);
    }

    // ------------------------------------------- the two files do not agree

    @Test
    void anEventThatNamesAFeatureNotInTheFeatureModelIsNamedWithItsFeature() {
        assertThatThrownBy(() -> loader.loadFromContent(FEATURE_MODEL,
                TestModels.testInput("OrRoot_ESGFx_unknownFeature.mxe")))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageStartingWith("The feature model and the ESG-Fx do not agree: the ESG-Fx names a "
                        + "feature that is not in the feature model: Vidoe (event play video).");
    }

    @Test
    void severalUnknownFeaturesAreListedWithTheirEvents() {
        String featureModel = TestModels.featureModelOf("Player", "Audio", "Video");
        String esgFx = TestModels.esgFxOf("play/Audio", "show/Vidoe", "record/Vidoe", "zoom/Vidoe", "print/Paper");

        assertThatThrownBy(() -> loader.loadFromContent(featureModel, esgFx))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageContaining("the ESG-Fx names 2 features that are not in the feature model: "
                        + "Vidoe (events show, record and 1 more), Paper (event print).");
    }

    @Test
    void theEsgFxOfAnotherProductLineIsRefusedAsSuch() {
        assertThatThrownBy(() -> loader.loadFromContent(FEATURE_MODEL,
                TestModels.testInput("CoffeeMachine_ESGFx.mxe")))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageStartingWith("The feature model and the ESG-Fx do not belong to the same product line:")
                .hasMessageContaining("CoffeeMachine");
    }

    @Test
    void aNegatedExpressionIsCheckedByItsFeature() {
        String featureModel = TestModels.featureModelOf("Machine", "Free", "Paid");

        // !Free names the feature Free, which is in the model.
        loader.loadFromContent(featureModel, TestModels.esgFxOf("pay/!Free", "serve/Free", "bill/Paid"));

        assertThatThrownBy(() -> loader.loadFromContent(featureModel,
                TestModels.esgFxOf("pay/!Fre", "serve/Free", "bill/Paid")))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageContaining("not in the feature model: Fre (event pay).");
    }

    @Test
    void anEventWithoutAFeatureExpressionIsNamed() {
        String featureModel = TestModels.featureModelOf("Machine", "Free");

        assertThatThrownBy(() -> loader.loadFromContent(featureModel, TestModels.esgFxOf("serve/Free", "pay")))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageStartingWith("These events of the ESG-Fx have no feature expression: pay.");
    }

    @Test
    void aConcreteFeatureThatNoEventNamesIsReported() {
        String featureModel = TestModels.featureModelOf("Machine", "Free", "Paid");

        assertThatThrownBy(() -> loader.loadFromContent(featureModel, TestModels.esgFxOf("serve/Free")))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageStartingWith("These features label no event: Paid.");
    }

    // ------------------------------------------------ empty and wrong files

    @Test
    void anEmptyFileIsRefusedByName() {
        assertThatThrownBy(() -> loader.loadFromContent("", ESG_FX))
                .isInstanceOf(InvalidModelException.class)
                .hasMessage("Feature model file is missing or empty.");
        assertThatThrownBy(() -> loader.loadFromContent(FEATURE_MODEL, "   \n"))
                .isInstanceOf(InvalidModelException.class)
                .hasMessage("ESG-Fx file is missing or empty.");
        assertThatThrownBy(() -> loader.loadFromContent(FEATURE_MODEL, null))
                .isInstanceOf(InvalidModelException.class)
                .hasMessage("ESG-Fx file is missing or empty.");
    }

    @Test
    void aFileThatIsNotWellFormedXmlIsRefusedByName() {
        assertThatThrownBy(() -> loader.loadFromContent("<featureModel><struct>", ESG_FX))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageStartingWith("Feature model file is not well-formed XML");
        assertThatThrownBy(() -> loader.loadFromContent(FEATURE_MODEL, "<mxGraphModel><root>"))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageStartingWith("ESG-Fx file is not well-formed XML");
    }

    @Test
    void aWellFormedFileOfAnotherKindIsRefusedWithItsOutermostElement() {
        String notAModel = TestModels.testInput("NotAModel.xml");

        assertThatThrownBy(() -> loader.loadFromContent(notAModel, ESG_FX))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageStartingWith("Feature model file is not a FeatureIDE feature model: its outermost "
                        + "element is <notes>, where <featureModel> is expected.");
        assertThatThrownBy(() -> loader.loadFromContent(FEATURE_MODEL, notAModel))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageStartingWith("ESG-Fx file is not an ESG-Fx")
                .hasMessageContaining("its outermost element is <notes>, where <mxGraphModel> is expected.");
        // The two files handed in the wrong way round.
        assertThatThrownBy(() -> loader.loadFromContent(ESG_FX, FEATURE_MODEL))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageContaining("its outermost element is <mxGraphModel>, where <featureModel> is expected.");
    }

    @Test
    void textThatIsNeitherXmlNorUvlIsRefusedAsUvl() {
        assertThatThrownBy(() -> loader.loadFromContent(TestModels.testInput("NotAModel.uvl"), ESG_FX))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageStartingWith("The UVL file could not be read:");
    }

    // ----------------------------------------------- document type, and size

    @Test
    void aDocumentTypeDeclarationIsRefusedInEitherFile() {
        assertThatThrownBy(() -> loader.loadFromContent(TestModels.testInput("Doctype.xml"), ESG_FX))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageStartingWith("Feature model must not declare a document type (<!DOCTYPE ...>).");

        String esgFxWithDoctype = ESG_FX.replaceFirst("<mxGraphModel>",
                "<!DOCTYPE mxGraphModel [ <!ENTITY x SYSTEM \"file:///etc/hostname\"> ]><mxGraphModel>");
        assertThat(esgFxWithDoctype).contains("<!DOCTYPE");
        assertThatThrownBy(() -> loader.loadFromContent(FEATURE_MODEL, esgFxWithDoctype))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageStartingWith("ESG-Fx must not declare a document type (<!DOCTYPE ...>).");
    }

    @Test
    void anExternalEntityIsNeverResolved() {
        // The refusal comes before any parser that would resolve the entity,
        // so the message cannot carry the content of the file it points at.
        assertThatThrownBy(() -> loader.loadFromContent(TestModels.testInput("Doctype.xml"), ESG_FX))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageNotContaining("hostname");
    }

    @Test
    void aFileOfOneMegabyteIsAcceptedAndALargerOneRefused() {
        assertThat(EsgFxModelLoader.MAX_MODEL_BYTES).isEqualTo(1024 * 1024);

        String atTheLimit = paddedTo(FEATURE_MODEL, EsgFxModelLoader.MAX_MODEL_BYTES);
        assertThat(loader.loadFromContent(atTheLimit, ESG_FX).getFeatureExpressionMap()).hasSize(3);

        String overTheLimit = paddedTo(FEATURE_MODEL, EsgFxModelLoader.MAX_MODEL_BYTES + 1);
        assertThatThrownBy(() -> loader.loadFromContent(overTheLimit, ESG_FX))
                .isInstanceOf(InvalidModelException.class)
                .hasMessage("Feature model file is larger than the 1024 KB limit.");
        assertThatThrownBy(() -> loader.loadFromContent(FEATURE_MODEL, paddedTo(ESG_FX,
                EsgFxModelLoader.MAX_MODEL_BYTES + 1)))
                .isInstanceOf(InvalidModelException.class)
                .hasMessage("ESG-Fx file is larger than the 1024 KB limit.");
    }

    /** The same XML document with white space after it, up to the given size in bytes. */
    private static String paddedTo(String xml, int bytes) {
        int missing = bytes - xml.getBytes(StandardCharsets.UTF_8).length;
        return xml + " ".repeat(missing);
    }
}
