package tr.edu.iyte.esgfx.web.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import tr.edu.iyte.esgfx.api.LoadedSplModel;
import tr.edu.iyte.esgfx.api.SingleProductTestGenerationAPI;
import tr.edu.iyte.esgfx.web.TestModels;

/**
 * Feature models in the Universal Variability Language: the Boolean part is
 * read, what is left out is reported, and the rest is refused with a message.
 */
class UvlImportTest {

    private final UvlConverter converter = new UvlConverter();
    private final EsgFxModelLoader loader = new EsgFxModelLoader(converter);

    private static final String COFFEE_MACHINE_ESG_FX = TestModels.testInput("CoffeeMachine_ESGFx.mxe");

    @Test
    void aBooleanUvlModelIsReadWithoutANote() throws Exception {
        String uvl = TestModels.testInput("CoffeeMachine.uvl");

        assertThat(UvlConverter.looksLikeUvl(uvl)).isTrue();
        assertThat(loader.read(uvl).notes()).isEmpty();

        LoadedSplModel model = loader.loadFromContent(uvl, COFFEE_MACHINE_ESG_FX);
        // The ten features that label an event: the nine concrete ones and the
        // root, which the first event names. The product count is that of the
        // test plan, case J1.
        assertThat(model.getFeatureExpressionMap()).hasSize(10).containsKey("CoffeeMachine");
        assertThat(SingleProductTestGenerationAPI.countValidConfigurations(model)).isEqualTo(90);
    }

    @Test
    void featureIdeXmlIsNotTakenForUvl() {
        String xml = TestModels.testInput("OrRoot.xml");

        assertThat(UvlConverter.looksLikeUvl(xml)).isFalse();
        UvlConverter.Translation read = loader.read(xml);
        assertThat(read.featureIdeXml()).isEqualTo(xml);
        assertThat(read.notes()).isEmpty();
    }

    @Test
    void aTypedFeatureIsRefusedWithItsNameAndType() {
        assertThatThrownBy(() -> loader.loadFromContent(TestModels.testInput("CoffeeMachine_typed.uvl"),
                COFFEE_MACHINE_ESG_FX))
                .isInstanceOf(InvalidModelException.class)
                .hasMessage("The feature \"CupSize\" has the type INT. Only Boolean features are supported.");
    }

    @Test
    void anAttributeOtherThanAbstractIsLeftOutAndReported() throws Exception {
        String uvl = "features\n\tApp\n\t\toptional\n\t\t\tSync {Price 3}\n";

        UvlConverter.Translation translation = converter.translate(uvl);

        assertThat(translation.notes()).anySatisfy(note -> assertThat(note)
                .startsWith("Attributes other than abstract are not used and were left out: Price of Sync."));
        assertThat(translation.featureIdeXml()).doesNotContain("Price");

        // The products are those of the model without the attribute.
        LoadedSplModel model = loader.loadFromContent(uvl, TestModels.esgFxOf("open/App", "sync/Sync"));
        assertThat(SingleProductTestGenerationAPI.countValidConfigurations(model)).isEqualTo(2);
    }

    @Test
    void theAbstractAttributeIsKept() {
        String uvl = "features\n\tMail\n\t\toptional\n\t\t\tSecurity {abstract}\n"
                + "\t\t\t\toptional\n\t\t\t\t\tEncrypt\n\t\t\t\t\tSign\n";

        UvlConverter.Translation translation = converter.translate(uvl);

        assertThat(translation.notes()).isEmpty();
        // Security is abstract, so it need not label an event.
        LoadedSplModel model = loader.loadFromContent(uvl,
                TestModels.esgFxOf("open/Mail", "encrypt/Encrypt", "sign/Sign"));
        assertThat(model.getFeatureExpressionMap()).containsOnlyKeys("Mail", "Encrypt", "Sign");
    }

    @Test
    void severalGroupsUnderOneFeatureAreReportedAndKeepTheProducts() throws Exception {
        String uvl = TestModels.testInput("CoffeeMachine_groups.uvl");

        assertThat(loader.read(uvl).notes()).anySatisfy(note -> assertThat(note)
                .contains("were read as optional features with constraints. The products are the same."));
    }

    @Test
    void whatIsNotBooleanIsRefusedWithAMessage() {
        assertThatThrownBy(() -> converter.translate(
                "features\n\tApp {Price 3}\n\t\toptional\n\t\t\tA {Price 2}\n\nconstraints\n\tsum(Price) < 4\n"))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageContaining("is not a Boolean constraint.");
        assertThatThrownBy(() -> converter.translate(
                "imports\n\tother\nfeatures\n\tApp\n\t\toptional\n\t\t\tother.Thing\n"))
                .isInstanceOf(InvalidModelException.class)
                .hasMessageContaining("Imports are not supported");
    }

    @Test
    void aModelWrittenAsUvlAndReadAgainHasTheSameFeaturesAndProducts() throws Exception {
        String xml = TestModels.caseFile("Elevator/configs/model.xml");
        String esgFx = TestModels.caseFile("Elevator/El_ESGFx.mxe");

        String uvl = converter.toUvl(xml);
        assertThat(UvlConverter.looksLikeUvl(uvl)).isTrue();

        LoadedSplModel fromXml = loader.loadFromContent(xml, esgFx);
        LoadedSplModel fromUvl = loader.loadFromContent(uvl, esgFx);
        assertThat(fromUvl.getFeatureExpressionMap().keySet())
                .isEqualTo(fromXml.getFeatureExpressionMap().keySet());
        assertThat(SingleProductTestGenerationAPI.countValidConfigurations(fromUvl))
                .isEqualTo(SingleProductTestGenerationAPI.countValidConfigurations(fromXml))
                .isEqualTo(42);
    }
}
