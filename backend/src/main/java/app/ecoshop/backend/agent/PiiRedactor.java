package app.ecoshop.backend.agent;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Redacción de PII antes de llamar al IA Core (ARCHITECTURE §4.2). Sustituye correos, teléfonos,
 * documentos nacionales conocidos por país, códigos postales, secuencias de 13 a 19 dígitos
 * (posibles tarjetas), frases estructuradas de dirección y formas como "mi nombre es…" por
 * {@link #PLACEHOLDER}. Es una detección basada en patrones: la v1 es un prototipo y no garantiza
 * reconocer todas las formas de dato personal.
 *
 * <p>Cuando aparece sensibilidad que el filtro local no puede redactar con seguridad, el texto
 * completo se sustituye por {@link #BLOCKED} y {@code blocked} queda en {@code true}: así el valor
 * sensible nunca se envía al IA Core ni se persiste en {@code agent_interactions} (§4.2, §15.8).
 */
@Component
public class PiiRedactor {

    public static final String PLACEHOLDER = "[dato oculto]";

    /** Texto seguro que reemplaza por completo a un mensaje con sensibilidad no redactable. */
    public static final String BLOCKED = "[mensaje bloqueado por política de datos]";

    /** Resultado de la redacción: el texto sustituido y si quedó sensibilidad no redactable. */
    public record Result(String text, boolean blocked) {}

    private static final List<Pattern> REDACTION_PATTERNS = List.of(
            // Correos electrónicos.
            Pattern.compile("[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}.-]+\\.[\\p{L}]{2,}", Pattern.CASE_INSENSITIVE),
            // Documentos nacionales (MX): CURP y RFC.
            Pattern.compile("\\b[A-Z][AEIOUX][A-Z]{2}\\d{6}[HM][A-Z]{5}[0-9A-Z]\\d\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b[A-ZÑ&]{3,4}\\d{6}[A-Z0-9]{3}\\b", Pattern.CASE_INSENSITIVE),
            // Tarjetas: secuencias de 13 a 19 dígitos (con separadores opcionales).
            Pattern.compile("(?<!\\d)(?:\\d[ \\t.\\-]?){12,18}\\d(?!\\d)"),
            // Teléfonos.
            Pattern.compile("(?<!\\d)(?:\\+?\\d{1,3}[ \\t.\\-]?)?(?:\\(?\\d{2,4}\\)?[ \\t.\\-]?)?\\d{3,4}[ \\t.\\-]?\\d{4}(?!\\d)"),
            // Código postal contextual.
            Pattern.compile("(?i)\\b(?:c\\.?\\s?p\\.?|c[oó]digo\\s+postal)\\s*:?\\s*\\d{5}\\b"),
            // Frases estructuradas de dirección.
            Pattern.compile("(?i)\\b(?:calle|avenida|av\\.|boulevard|blvd\\.|colonia|col\\.|fraccionamiento|privada|cerrada|andador|calzada|paseo|carretera|circuito|prolongaci[oó]n|manzana|mza\\.?|lote|interior|int\\.|exterior|ext\\.|departamento|depto\\.|no\\.|n[uú]m\\.?)\\s+[^\\n,.;]{1,80}"),
            // Formas comunes de nombre propio ("mi nombre es…", "me llamo…").
            Pattern.compile("(?i)\\b(?:mi\\s+nombre\\s+es|me\\s+llamo|mis\\s+apellidos\\s+son|mi\\s+apellido\\s+es)\\s+[\\p{L}][\\p{L}'’-]*(?:\\s+[\\p{L}][\\p{L}'’-]*){0,3}"));

    // Sensibilidad que el filtro local no puede redactar con seguridad: el Backend no la envía al
    // IA Core y responde con el fallback (ARCHITECTURE §4.2). Se documenta como limitación conocida.
    private static final List<Pattern> UNREDACTABLE_PATTERNS = List.of(
            Pattern.compile("(?<!\\d)\\d{20,}(?!\\d)"),
            Pattern.compile("(?i)\\b(?:cvv2?|cvc|nip|clabe)\\b"));

    /**
     * Redacta un texto. {@code blocked} es verdadero cuando se detecta sensibilidad que no puede
     * redactarse con seguridad; en ese caso el texto devuelto es {@link #BLOCKED}, de modo que el
     * llamador nunca envía ni persiste el valor original.
     */
    public Result redact(String input) {
        if (input == null) {
            return new Result(null, false);
        }
        boolean blocked = UNREDACTABLE_PATTERNS.stream().anyMatch(pattern -> pattern.matcher(input).find());
        if (blocked) {
            return new Result(BLOCKED, true);
        }
        String redacted = input;
        for (Pattern pattern : REDACTION_PATTERNS) {
            redacted = pattern.matcher(redacted).replaceAll(Matcher.quoteReplacement(PLACEHOLDER));
        }
        return new Result(redacted, false);
    }
}
