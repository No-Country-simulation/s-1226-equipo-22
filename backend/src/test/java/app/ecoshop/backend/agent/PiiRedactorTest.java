package app.ecoshop.backend.agent;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Redacción de PII antes de llamar al IA Core (ARCHITECTURE §4.2). */
class PiiRedactorTest {

    private final PiiRedactor redactor = new PiiRedactor();

    @Test
    void nullInputIsIgnored() {
        PiiRedactor.Result result = redactor.redact(null);
        assertThat(result.text()).isNull();
        assertThat(result.blocked()).isFalse();
    }

    @Test
    void plainQuestionIsUnchanged() {
        String text = "¿Cuánta agua gasta una camiseta de algodón?";
        PiiRedactor.Result result = redactor.redact(text);
        assertThat(result.text()).isEqualTo(text);
        assertThat(result.blocked()).isFalse();
    }

    @Test
    void redactsEmailAddresses() {
        PiiRedactor.Result result = redactor.redact("Escríbeme a ana.perez@example.com, por favor");
        assertThat(result.text()).contains(PiiRedactor.PLACEHOLDER).doesNotContain("ana.perez@example.com");
        assertThat(result.blocked()).isFalse();
    }

    @Test
    void redactsMexicanCurp() {
        PiiRedactor.Result result = redactor.redact("Mi CURP es GAAA000101HDFXXX01 y ya");
        assertThat(result.text()).contains(PiiRedactor.PLACEHOLDER).doesNotContain("GAAA000101HDFXXX01");
    }

    @Test
    void redactsCardLikeDigitSequences() {
        PiiRedactor.Result result = redactor.redact("Mi tarjeta es 4111111111111111 gracias");
        assertThat(result.text()).contains(PiiRedactor.PLACEHOLDER).doesNotContain("4111111111111111");
        assertThat(result.blocked()).isFalse();
    }

    @Test
    void redactsPhoneNumbers() {
        PiiRedactor.Result result = redactor.redact("Llámame al 55 1234 5678 mañana");
        assertThat(result.text()).contains(PiiRedactor.PLACEHOLDER).doesNotContain("1234").doesNotContain("5678");
    }

    @Test
    void redactsPostalCodeAddressAndName() {
        assertThat(redactor.redact("Mi código postal 06600").text())
                .contains(PiiRedactor.PLACEHOLDER).doesNotContain("06600");
        assertThat(redactor.redact("Vivo en calle Reforma 123").text())
                .contains(PiiRedactor.PLACEHOLDER).doesNotContain("Reforma");
        assertThat(redactor.redact("Hola, mi nombre es Juan Pérez").text())
                .contains(PiiRedactor.PLACEHOLDER).doesNotContain("Juan");
    }

    @Test
    void unredactableSensitivityIsBlocked() {
        assertThat(redactor.redact("mi cvv es 123").blocked()).isTrue();
        assertThat(redactor.redact("número 12345678901234567890").blocked()).isTrue();
        assertThat(redactor.redact("texto normal sin datos").blocked()).isFalse();
    }

    @Test
    void blockedTextNeverKeepsTheSensitiveValues() {
        PiiRedactor.Result cvv = redactor.redact("mi cvv es 123");
        assertThat(cvv.text()).isEqualTo(PiiRedactor.BLOCKED).doesNotContain("123");

        assertThat(redactor.redact("mi clabe es 032180000118359719").text())
                .doesNotContain("032180000118359719");
        assertThat(redactor.redact("referencia 12345678901234567890").text())
                .doesNotContain("12345678901234567890");
    }
}
