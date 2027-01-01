package app.ecoshop.backend.brand;

import java.text.Normalizer;
import java.util.Locale;

/** Normaliza nombres a identificadores de URL estables (ARCHITECTURE §3.3). */
final class Slugs {
    private Slugs() {}

    static String slugify(String value) {
        if (value == null) return "";
        String withoutMarks = Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return withoutMarks.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }
}
