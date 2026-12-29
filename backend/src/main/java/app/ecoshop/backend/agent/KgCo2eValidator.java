package app.ecoshop.backend.agent;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Validación de cifras de huella (ARCHITECTURE §5.2, §18.1): toda cifra de kg CO2e que aparezca en la
 * respuesta del IA Core debe estar respaldada por una medición ambiental del contexto enviado, no
 * por cualquier número. Si el agente cita una cifra que no existe en el contexto, la respuesta se
 * descarta y el Backend aplica el fallback. Es la última defensa contra un dato inventado (R8).
 *
 * <p>Solo se consideran respaldadas las cifras que en el {@code text} de un bloque aparecen junto a
 * una unidad de CO2e y las que en {@code data} cuelgan de una clave de huella (por ejemplo
 * {@code footprint_kg_co2e}); así cantidades, años o identificadores no validan una cifra ambiental.
 */
@Component
public class KgCo2eValidator {

    /** Cifra asociada a una unidad de huella: "0.29 kg CO2e", "12 CO2e", "0,5 kg de CO2e". */
    private static final Pattern FOOTPRINT_FIGURE = Pattern.compile(
            "(\\d+(?:[.,]\\d+)?)\\s*(?:kg?|kilos?|toneladas?)?\\s*(?:de\\s+)?(?:co2e|co₂e)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,]\\d+)?");

    /** Devuelve {@code true} cuando todas las cifras de CO2e de {@code answer} están respaldadas. */
    public boolean isGrounded(String answer, List<AiContextBlock> blocks) {
        if (answer == null || answer.isBlank()) {
            return true;
        }
        Set<BigDecimal> figures = collect(answer);
        if (figures.isEmpty()) {
            return true;
        }
        Set<BigDecimal> grounded = new HashSet<>();
        for (AiContextBlock block : blocks) {
            grounded.addAll(collect(block.text()));
            if (block.data() != null) {
                block.data().forEach((key, value) -> {
                    if (isFootprintKey(key)) {
                        collectNumbers(value == null ? null : value.toString(), grounded);
                    }
                });
            }
        }
        return grounded.containsAll(figures);
    }

    /** Cifras de CO2e explícitas de un texto (las que llevan unidad de huella). */
    private static Set<BigDecimal> collect(String text) {
        Set<BigDecimal> figures = new HashSet<>();
        if (text == null) {
            return figures;
        }
        Matcher matcher = FOOTPRINT_FIGURE.matcher(text);
        while (matcher.find()) {
            BigDecimal value = parse(matcher.group(1));
            if (value != null) {
                figures.add(value);
            }
        }
        return figures;
    }

    /** Números sin unidad, usados solo para valores de {@code data} bajo una clave de huella. */
    private static void collectNumbers(String text, Set<BigDecimal> target) {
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

    /** Una clave de {@code data} representa una medición de huella si nombra CO2e o footprint. */
    private static boolean isFootprintKey(String key) {
        String normalized = key.toLowerCase(Locale.ROOT);
        return normalized.contains("co2") || normalized.contains("footprint");
    }

    private static BigDecimal parse(String raw) {
        try {
            return new BigDecimal(raw.replace(',', '.')).stripTrailingZeros();
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
