package app.ecoshop.backend.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Validación de cifras kg CO2e respaldadas por el contexto (ARCHITECTURE §18.1). */
class KgCo2eValidatorTest {

    private final KgCo2eValidator validator = new KgCo2eValidator();

    private static AiContextBlock faq(String text) {
        return new AiContextBlock("faq_1", ContextBlockType.FAQ, "FAQ", text, null);
    }

    @Test
    void answerWithoutFiguresIsGrounded() {
        assertThat(validator.isGrounded("No tengo esa información.", List.of(faq("texto sin cifras")))).isTrue();
        assertThat(validator.isGrounded(null, List.of())).isTrue();
        assertThat(validator.isGrounded("   ", List.of())).isTrue();
    }

    @Test
    void figureBackedByContextTextIsGrounded() {
        assertThat(validator.isGrounded("Su huella es de 0.50 kg CO2e.",
                List.of(faq("La huella estimada es de 0.50 kg CO2e por unidad.")))).isTrue();
    }

    @Test
    void figureNotPresentInContextIsRejected() {
        assertThat(validator.isGrounded("Su huella es de 9.99 kg CO2e.",
                List.of(faq("La huella estimada es de 0.50 kg CO2e por unidad.")))).isFalse();
    }

    @Test
    void figureBackedByContextDataIsGrounded() {
        AiContextBlock block = new AiContextBlock(
                "prd_1", ContextBlockType.PRODUCT_IMPACT, "Producto", null, Map.of("footprint_kg_co2e", "0.29"));
        assertThat(validator.isGrounded("La huella es de 0.29 kg CO2e.", List.of(block))).isTrue();
    }

    @Test
    void decimalCommaIsNormalized() {
        assertThat(validator.isGrounded("0,5 kg de CO2e por unidad", List.of(faq("Huella: 0.5 kg CO2e")))).isTrue();
    }
}
