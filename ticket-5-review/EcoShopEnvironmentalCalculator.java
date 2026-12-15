import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/** Cálculo de impacto ambiental según la fórmula base de Architecture 1.3. */
public final class EcoShopEnvironmentalCalculator {

    private EcoShopEnvironmentalCalculator() {}

    private static final MathContext MC = MathContext.DECIMAL128;

    public enum ImpactLevel { LOW_IMPACT, MEDIUM_IMPACT, HIGH_IMPACT, NEUTRAL, UNRATED }

    /** Resumen aritmético interno; ImpactService es el único que persiste product_impact. */
    public record CalculationResult(
            BigDecimal materialsAndPackagingKgCo2e,
            BigDecimal transportKgCo2e,
            BigDecimal totalKgCo2e,
            String factorSetVersion,
            String formula) {}

    /**
     * E_total = E_materiales + E_empaque + E_transporte.
     * Si hay declaredFootprintKgCo2e, reemplaza materiales y empaque.
     */
    public static CalculationResult calculate(
            EcoShopEnvironmentalModel.ImpactInput input,
            String destinationCountry,
            EcoShopEnvironmentalModel.EmissionFactorSet factorSet,
            List<EcoShopEnvironmentalModel.EmissionFactor> factors,
            EcoShopEnvironmentalModel.CountryDistance distance,
            EcoShopEnvironmentalModel.EmissionFactor transportFactor) {
        Objects.requireNonNull(input, "Faltan los datos de impacto.");
        requireActiveFactorSet(factorSet);
        requireValidInput(input);
        requireValidDistance(distance, input, destinationCountry);
        requireFactor(transportFactor, factorSet.version(), EcoShopEnvironmentalModel.FactorKind.TRANSPORT,
                "kg CO2e/t-km");

        var materialMassKg = totalMass(input.materials());
        var packagingMassKg = input.noPackaging() ? BigDecimal.ZERO : totalMass(input.packaging());
        var massTotalKg = materialMassKg.add(packagingMassKg, MC);
        var materialAndPackaging = input.declaredFootprintKgCo2e() == null
                ? sumMaterialEmissions(input.materials(), input.packaging(), input.noPackaging(), factors, factorSet.version())
                : input.declaredFootprintKgCo2e();

        var massTotalTons = massTotalKg.divide(new BigDecimal("1000"), MC);
        var transport = massTotalTons
                .multiply(distance.distanceKm(), MC)
                .multiply(transportFactor.value(), MC);
        var total = roundForCalculation(materialAndPackaging.add(transport, MC));
        var formula = input.declaredFootprintKgCo2e() == null
                ? "E_total = E_materiales + E_empaque + E_transporte"
                : "E_total = E_declarado + E_transporte";
        return new CalculationResult(
                materialAndPackaging, transport, total, factorSet.version(), formula);
    }

    /** E_materiales y E_empaque son sumas masa_kg × FE_material. */
    private static BigDecimal sumMaterialEmissions(
            List<EcoShopEnvironmentalModel.MaterialInput> materials,
            List<EcoShopEnvironmentalModel.MaterialInput> packaging,
            boolean noPackaging,
            List<EcoShopEnvironmentalModel.EmissionFactor> factors,
            String factorSetVersion) {
        var total = sumMaterialLines(materials, factors, factorSetVersion);
        if (!noPackaging) total = total.add(sumMaterialLines(packaging, factors, factorSetVersion), MC);
        return total;
    }

    private static BigDecimal sumMaterialLines(
            List<EcoShopEnvironmentalModel.MaterialInput> lines,
            List<EcoShopEnvironmentalModel.EmissionFactor> factors,
            String factorSetVersion) {
        var total = BigDecimal.ZERO;
        for (var line : lines) {
            var factor = factors == null ? null : factors.stream()
                    .filter(candidate -> candidate != null && candidate.code() != null
                            && candidate.code().equals(line.materialCode()))
                    .findFirst().orElse(null);
            requireFactor(factor, factorSetVersion, EcoShopEnvironmentalModel.FactorKind.MATERIAL, "kg CO2e/kg");
            total = total.add(line.massKg().multiply(factor.value(), MC), MC);
        }
        return total;
    }

    /** masa_total = Σ masa_materiales + Σ masa_empaque. */
    private static BigDecimal totalMass(List<EcoShopEnvironmentalModel.MaterialInput> lines) {
        if (lines == null || lines.isEmpty()) return BigDecimal.ZERO;
        return lines.stream().map(EcoShopEnvironmentalModel.MaterialInput::massKg)
                .reduce(BigDecimal.ZERO, (left, right) -> left.add(right, MC));
    }

    /** r = E_total / línea_base; los umbrales provienen de impact_config. */
    public static ImpactLevel classify(
            BigDecimal totalKgCo2e,
            BigDecimal baselineKgCo2e,
            BigDecimal lowMaxRatio,
            BigDecimal mediumMaxRatio,
            boolean carbonNeutralVerifiedAndNotExpired) {
        requirePositive(totalKgCo2e, "totalKgCo2e");
        if (carbonNeutralVerifiedAndNotExpired) return ImpactLevel.NEUTRAL;
        if (baselineKgCo2e == null) return ImpactLevel.UNRATED;
        requirePositive(baselineKgCo2e, "baselineKgCo2e");
        requirePositive(lowMaxRatio, "lowMaxRatio");
        requirePositive(mediumMaxRatio, "mediumMaxRatio");
        if (lowMaxRatio.compareTo(mediumMaxRatio) >= 0) {
            throw new IllegalArgumentException("lowMaxRatio debe ser menor que mediumMaxRatio.");
        }
        var ratio = totalKgCo2e.divide(baselineKgCo2e, MC);
        if (ratio.compareTo(lowMaxRatio) <= 0) return ImpactLevel.LOW_IMPACT;
        if (ratio.compareTo(mediumMaxRatio) <= 0) return ImpactLevel.MEDIUM_IMPACT;
        return ImpactLevel.HIGH_IMPACT;
    }

    public static ImpactLevel classify(
            CalculationResult result,
            EcoShopEnvironmentalModel.CategoryBaseline baseline,
            BigDecimal lowMaxRatio,
            BigDecimal mediumMaxRatio,
            boolean carbonNeutralVerifiedAndNotExpired) {
        Objects.requireNonNull(result, "Falta el resultado del cálculo.");
        if (baseline == null) {
            return classify(result.totalKgCo2e(), null, lowMaxRatio, mediumMaxRatio,
                    carbonNeutralVerifiedAndNotExpired);
        }
        var errors = EcoShopEnvironmentalModel.validateBaseline(baseline);
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join(" ", errors));
        if (!result.factorSetVersion().equals(baseline.factorSetVersion())) {
            throw new IllegalArgumentException("La línea base debe corresponder a la versión de factores del cálculo.");
        }
        return classify(result.totalKgCo2e(), baseline.kgCo2ePerUnit(), lowMaxRatio, mediumMaxRatio,
                carbonNeutralVerifiedAndNotExpired);
    }

    /** Redondeo de cálculo y de presentación según Architecture 1.3. */
    public static BigDecimal roundForCalculation(BigDecimal value) {
        Objects.requireNonNull(value, "value no puede ser null.");
        return value.setScale(3, RoundingMode.HALF_UP);
    }

    public static BigDecimal roundForPresentation(BigDecimal value) {
        Objects.requireNonNull(value, "value no puede ser null.");
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static void requireActiveFactorSet(EcoShopEnvironmentalModel.EmissionFactorSet set) {
        Objects.requireNonNull(set, "Falta el conjunto de factores.");
        if (set.status() != EcoShopEnvironmentalModel.FactorSetStatus.ACTIVE) {
            throw new IllegalArgumentException("El cálculo solo admite el conjunto ACTIVE.");
        }
    }

    private static void requireValidInput(EcoShopEnvironmentalModel.ImpactInput input) {
        var errors = EcoShopEnvironmentalModel.validateImpactInput(input);
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join(" ", errors));
    }

    private static void requireValidDistance(
            EcoShopEnvironmentalModel.CountryDistance distance,
            EcoShopEnvironmentalModel.ImpactInput input,
            String destinationCountry) {
        Objects.requireNonNull(distance, "Falta la distancia de transporte.");
        var errors = EcoShopEnvironmentalModel.validateDistance(distance);
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join(" ", errors));
        if (!input.originCountry().equals(distance.originCountry())
                || !destinationCountry.equals(distance.destinationCountry())
                || input.transportMode() != distance.mode()) {
            throw new IllegalArgumentException("La distancia debe coincidir con origen, destino y modo elegidos.");
        }
    }

    private static void requireFactor(
            EcoShopEnvironmentalModel.EmissionFactor factor,
            String version,
            EcoShopEnvironmentalModel.FactorKind expectedKind,
            String expectedUnit) {
        Objects.requireNonNull(factor, "Falta un factor de emisión requerido.");
        var errors = EcoShopEnvironmentalModel.validateFactor(factor);
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join(" ", errors));
        if (!version.equals(factor.setVersion())) throw new IllegalArgumentException("No mezclar versiones de factores.");
        if (factor.kind() != expectedKind || !expectedUnit.equals(factor.unit())) {
            throw new IllegalArgumentException("Tipo o unidad de factor incompatibles.");
        }
    }

    private static void requirePositive(BigDecimal value, String field) {
        if (value == null || value.signum() <= 0) throw new IllegalArgumentException(field + " debe ser mayor que cero.");
    }
}
