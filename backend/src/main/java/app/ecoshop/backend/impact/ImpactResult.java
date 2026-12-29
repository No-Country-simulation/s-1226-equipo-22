package app.ecoshop.backend.impact;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ImpactResult(
        UUID productId, String country, BigDecimal footprintKgCo2e,
        @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal kgMaterials,
        @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal kgPackaging, BigDecimal kgTransport,
        @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal declaredFootprintKgCo2e,
        String quality, String level, @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal baselineKgCo2e,
        String factorSetVersion, Instant computedAt, String methodology,
        List<FactorSource> sources) {
    public record FactorSource(String code, String unit, BigDecimal value, String sourceName, int sourceYear) {}
}
