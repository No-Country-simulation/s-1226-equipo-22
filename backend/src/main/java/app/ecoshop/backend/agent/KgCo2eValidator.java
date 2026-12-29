package app.ecoshop.backend.agent;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Validación de cifras de huella (ARCHITECTURE §18.1): toda cifra de kg CO2e que aparezca en la
 * respuesta del IA Core debe estar presente en el {@code text} o el {@code data} de algún bloque de
 * contexto enviado. Si el agente cita una cifra que no existe en el contexto, la respuesta se
 * descarta y el Backend aplica el fallback. Es la última defensa contra un dato inventado (R8).
 */
@Component
public class KgCo2eValidator {

    /** Cifra asociada a una unidad de huella: "0.29 kg CO2e", "12 CO2e", "0,5 kg de CO2e". */
    private static final Pattern ANSWER_FIGURE = Pattern.compile(
            "(\\d+(?:[.,]\\d+)?)\\s*(?:kg?|kilos?|toneladas?)?\\s*(?:de\\s+)?(?:co2e|co₂e)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,]\\d+)?");

    /** Devuelve {@code true} cuando todas las cifras de CO2e de {@code answer} están respaldadas. */
    public boolean isGrounded(String answer, List<AiContextBlock> blocks) {
        if (answer == null || answer.isBlank()) {
            return true;
        }
        Set<BigDecimal> figures = new HashSet<>();
        Matcher matcher = ANSWER_FIGURE.matcher(answer);
        while (matcher.find()) {
            BigDecimal value = parse(matcher.group(1));
            if (value != null) {
                figures.add(value);
            }
        }
        if (figures.isEmpty()) {
            return true;
        }
        Set<BigDecimal> grounded = new HashSet<>();
        for (AiContextBlock block : blocks) {
            collect(block.text(), grounded);
            if (block.data() != null) {
                for (Object value : block.data().values()) {
                    collect(value == null ? null : value.toString(), grounded);
                }
            }
        }
        return grounded.containsAll(figures);
    }

    private static void collect(String text, Set<BigDecimal> target) {
        if (text == null) {
            return;
        }
        Matcher matcher = NUMBER.matcher(text);
        while (matcher.find()) {
            BigDecimal value = parse(matcher.group());
            if (value != null) {
                target.add(value);
            }
        }
    }

    private static BigDecimal parse(String raw) {
        try {
            return new BigDecimal(raw.replace(',', '.')).stripTrailingZeros();
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
