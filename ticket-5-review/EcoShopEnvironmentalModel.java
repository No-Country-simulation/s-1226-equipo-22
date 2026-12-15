import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Tipos y validaciones alineados con las tablas ambientales de Architecture 1.3. */
public final class EcoShopEnvironmentalModel {

    private EcoShopEnvironmentalModel() {}

    private static final Pattern ISO_COUNTRY = Pattern.compile("[A-Z]{2}");

    public enum FactorSetStatus { DRAFT, ACTIVE, RETIRED }
    public enum FactorKind { MATERIAL, TRANSPORT }
    public enum TransportMode { ROAD, SEA, AIR, RAIL }

    /** emission_factor_sets(version, status, published_at). */
    public record EmissionFactorSet(String version, FactorSetStatus status, Instant publishedAt) {}

    /** emission_factors(set_version, code, kind, unit, value, source_name, source_year, notes). */
    public record EmissionFactor(
            String setVersion,
            String code,
            FactorKind kind,
            String unit,
            BigDecimal value,
            String sourceName,
            Integer sourceYear,
            String notes) {}

    /** materials(code, name_es, kind). */
    public record Material(String code, String nameEs, String kind) {}

    /** country_distances(origin_country, destination_country, mode, distance_km). */
    public record CountryDistance(
            String originCountry,
            String destinationCountry,
            TransportMode mode,
            BigDecimal distanceKm) {}

    /** category_baselines(category_id, factor_set_version, kg_co2e_per_unit, source_name, source_year). */
    public record CategoryBaseline(
            String categoryId,
            String factorSetVersion,
            BigDecimal kgCo2ePerUnit,
            String sourceName,
            Integer sourceYear) {}

    /** Entrada declarada en impact-inputs; los materiales son mass_kg por material_code. */
    public record MaterialInput(String materialCode, BigDecimal massKg) {}

    public record ImpactInput(
            List<MaterialInput> materials,
            List<MaterialInput> packaging,
            boolean noPackaging,
            String originCountry,
            TransportMode transportMode,
            BigDecimal declaredFootprintKgCo2e) {}

    public static List<String> validateFactorSet(EmissionFactorSet set, List<EmissionFactor> factors) {
        var errors = new ArrayList<String>();
        if (set == null) return List.of("Falta el conjunto de factores.");
        required(set.version(), "version", errors);
        if (set.status() == null) errors.add("Falta status.");
        if (factors == null || factors.isEmpty()) errors.add("El conjunto debe contener factores.");
        else for (var factor : factors) {
            errors.addAll(validateFactor(factor));
            if (factor != null && set.version() != null && !set.version().equals(factor.setVersion())) {
                errors.add("Todos los factores deben pertenecer a la versión del conjunto.");
            }
        }
        return List.copyOf(errors);
    }

    public static List<String> validateFactorSets(List<EmissionFactorSet> sets) {
        if (sets == null || sets.isEmpty()) return List.of("Falta la lista de conjuntos de factores.");
        long activeCount = sets.stream().filter(set -> set != null && set.status() == FactorSetStatus.ACTIVE).count();
        if (activeCount != 1) return List.of("Debe existir exactamente un conjunto ACTIVE.");
        return List.of();
    }

    public static List<String> validateFactor(EmissionFactor factor) {
        var errors = new ArrayList<String>();
        if (factor == null) return List.of("Falta el factor de emisión.");
        required(factor.setVersion(), "setVersion", errors);
        required(factor.code(), "code", errors);
        required(factor.unit(), "unit", errors);
        required(factor.sourceName(), "sourceName", errors);
        required(factor.notes(), "notes", errors);
        if (factor.kind() == null) errors.add("Falta kind.");
        if (factor.value() == null || factor.value().signum() < 0) errors.add("value debe ser conocido y no negativo.");
        if (factor.sourceYear() == null || factor.sourceYear() <= 0) errors.add("sourceYear debe ser conocido y positivo.");
        if (factor.kind() == FactorKind.MATERIAL && !"kg CO2e/kg".equals(factor.unit())) {
            errors.add("Un factor MATERIAL debe expresarse en kg CO2e/kg.");
        }
        if (factor.kind() == FactorKind.TRANSPORT && !"kg CO2e/t-km".equals(factor.unit())) {
            errors.add("Un factor TRANSPORT debe expresarse en kg CO2e/t-km.");
        }
        return List.copyOf(errors);
    }

    public static List<String> validateMaterial(Material material) {
        var errors = new ArrayList<String>();
        if (material == null) return List.of("Falta el material.");
        required(material.code(), "code", errors);
        required(material.nameEs(), "nameEs", errors);
        required(material.kind(), "kind", errors);
        return List.copyOf(errors);
    }

    public static List<String> validateDistance(CountryDistance distance) {
        var errors = new ArrayList<String>();
        if (distance == null) return List.of("Falta la distancia entre países.");
        countryCode(distance.originCountry(), "originCountry", errors);
        countryCode(distance.destinationCountry(), "destinationCountry", errors);
        if (distance.mode() == null) errors.add("Falta mode.");
        if (distance.distanceKm() == null || distance.distanceKm().signum() <= 0) {
            errors.add("distanceKm debe ser mayor que cero.");
        }
        return List.copyOf(errors);
    }

    public static List<String> validateBaseline(CategoryBaseline baseline) {
        var errors = new ArrayList<String>();
        if (baseline == null) return List.of("Falta la línea base de categoría.");
        required(baseline.categoryId(), "categoryId", errors);
        required(baseline.factorSetVersion(), "factorSetVersion", errors);
        required(baseline.sourceName(), "sourceName", errors);
        if (baseline.kgCo2ePerUnit() == null || baseline.kgCo2ePerUnit().signum() <= 0) {
            errors.add("kgCo2ePerUnit debe ser mayor que cero.");
        }
        if (baseline.sourceYear() == null || baseline.sourceYear() <= 0) errors.add("sourceYear debe ser conocido y positivo.");
        return List.copyOf(errors);
    }

    public static List<String> validateImpactInput(ImpactInput input) {
        var errors = new ArrayList<String>();
        if (input == null) return List.of("Faltan los datos de impacto del producto.");
        validateMaterialInputs(input.materials(), "materials", false, errors);
        validateMaterialInputs(input.packaging(), "packaging", input.noPackaging(), errors);
        if (input.declaredFootprintKgCo2e() != null && input.declaredFootprintKgCo2e().signum() <= 0) {
            errors.add("declaredFootprintKgCo2e debe ser mayor que cero.");
        }
        if (input.noPackaging() && input.packaging() != null && !input.packaging().isEmpty()) {
            errors.add("noPackaging=true no puede coexistir con filas de packaging.");
        }
        countryCode(input.originCountry(), "originCountry", errors);
        if (input.transportMode() == null) errors.add("Falta transportMode.");
        return List.copyOf(errors);
    }

    private static void validateMaterialInputs(
            List<MaterialInput> inputs, String field, boolean allowEmpty, List<String> errors) {
        if (inputs == null || (inputs.isEmpty() && !allowEmpty)) {
            errors.add(field + " debe contener datos; vacío no equivale a cero.");
            return;
        }
        for (var input : inputs) {
            if (input == null) {
                errors.add(field + " contiene una fila vacía.");
                continue;
            }
            required(input.materialCode(), field + ".materialCode", errors);
            var mass = input.massKg();
            if (mass == null || mass.signum() <= 0) errors.add(field + ".massKg debe ser mayor que cero.");
            else if (mass.scale() > 3) errors.add(field + ".massKg admite hasta tres decimales.");
        }
    }

    private static void required(String value, String field, List<String> errors) {
        if (value == null || value.isBlank()) errors.add("Falta " + field + ".");
    }

    private static void countryCode(String code, String field, List<String> errors) {
        if (code == null || !ISO_COUNTRY.matcher(code).matches()) {
            errors.add(field + " debe ser un código ISO 3166-1 alfa-2.");
        }
    }
}
