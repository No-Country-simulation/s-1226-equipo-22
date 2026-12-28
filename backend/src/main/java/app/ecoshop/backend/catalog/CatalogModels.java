package app.ecoshop.backend.catalog;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CatalogModels {
    private CatalogModels() {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Brand(UUID id, String slug, String name, String logoPath) {}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record BrandProfile(UUID id, String slug, String name, String logoPath, String description) {}
    public record Category(UUID id, String slug, String name) {}
    public record Image(String filePath, Integer width, Integer height, String alt) {}
    public record Material(String code, String name, String massKg, @JsonProperty("is_packaging") boolean isPackaging) {}
    public record Price(String amount, String currency) {}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Sku(UUID id, String skuCode, Map<String, Object> attributes, Price price,
                      boolean inStock, int availableQuantity) {}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Breakdown(String materials, String packaging, String transport) {}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Impact(String country, String footprintKgCo2e, Breakdown breakdown, String quality,
                         String level, String categoryBaselineKgCo2e, String avoidedVsBaselineKgCo2e,
                         String factorSetVersion, String computedAt, String declaredFootprintKgCo2e) {}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Certification(String type, String issuer, String validUntil) {}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Product(UUID id, String slug, String name, String description, String status,
                          Brand brand, Category category, List<Image> images, List<Sku> skus,
                          List<Material> materials, String originCountry, String transportMode,
                          boolean noPackaging, Impact impact, List<Certification> certifications,
                          Instant createdAt, Instant updatedAt) {}
    public record Page(List<Product> items, int page, int pageSize, long total) {}
    public record Filters(List<Category> categories, List<String> materials, List<String> origins,
                          List<Brand> brands, List<String> impactLevels) {}
    public record LivePrice(UUID skuId, Price price, int availableQuantity, boolean inStock) {}
    public record Export(String country, List<Product> products, List<BrandProfile> brands,
                         List<Category> categories) {}
}
