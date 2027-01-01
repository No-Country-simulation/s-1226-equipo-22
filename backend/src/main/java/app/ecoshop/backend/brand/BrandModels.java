package app.ecoshop.backend.brand;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Contratos de entrada y salida de las operaciones administrativas de catálogo
 * (ARCHITECTURE §3.3, §3.4, §7.1, §9.1, §13.3).
 */
public final class BrandModels {
    private BrandModels() {}

    // Entradas

    public record BrandRegistration(String name, String slug, String description, String logoFileId, String logoPath) {}

    public record BrandCreate(
            String name, String slug, String description, String logoFileId, String logoPath, String ownerEmail) {}

    public record BrandUpdate(String name, String description, String logoFileId, String logoPath, String status) {}

    public record ProductCreate(String name, String slug, String description, UUID categoryId) {}

    public record ProductUpdate(String name, String description, UUID categoryId) {}

    public record MaterialInput(String materialCode, BigDecimal massKg) {}

    public record ImpactInputs(
            List<MaterialInput> materials,
            List<MaterialInput> packaging,
            String originCountry,
            String transportMode,
            Boolean noPackaging,
            BigDecimal declaredFootprintKgCo2e) {}

    public record ImageInput(String fileId, String filePath, Integer width, Integer height, String alt, Integer position) {}

    public record ImagesRequest(List<ImageInput> images) {}

    public record PriceInput(String country, String currency, BigDecimal amount) {}

    public record SkuCreate(
            String skuCode, Map<String, Object> attributes, Integer stockOnHand, Boolean active, List<PriceInput> prices) {}

    public record SkuUpdate(Map<String, Object> attributes, Boolean active) {}

    public record PricesRequest(List<PriceInput> prices) {}

    public record RateInput(String country, BigDecimal amount, BigDecimal freeOver) {}

    public record RatesRequest(List<RateInput> rates) {}

    public record InvitationCreate(String email, String role) {}

    // Salidas

    public record BrandView(
            UUID id, String slug, String name, String description, String logoFileId, String logoPath,
            String status, Instant createdAt, Instant updatedAt) {}

    public record ImageView(
            UUID id, String fileId, String filePath, Integer width, Integer height, String alt, int position) {}

    public record MaterialView(String materialCode, String name, String massKg, boolean packaging) {}

    public record PriceView(String country, String currency, String amount) {}

    public record SkuView(
            UUID id, String skuCode, Map<String, Object> attributes, boolean active,
            int stockOnHand, int stockReserved, int availableQuantity, List<PriceView> prices) {}

    public record ProductView(
            UUID id, UUID brandId, UUID categoryId, String slug, String name, String description, String status,
            String originCountry, String transportMode, boolean noPackaging, String declaredFootprintKgCo2e,
            List<MaterialView> materials, List<ImageView> images, List<SkuView> skus,
            Instant createdAt, Instant updatedAt) {}

    public record ShippingRateView(UUID id, String country, String amount, String freeOver) {}

    public record InvitationView(UUID id, String email, String role, String token, Instant expiresAt) {}

    public record InvitationAcceptance(UUID brandId, String role) {}

    public record MemberView(
            UUID id, UUID userId, String email, String displayName, String role, Instant createdAt) {}

    public record MembersView(List<MemberView> members, List<InvitationView> invitations) {}

    public record BrandCreated(BrandView brand, InvitationView ownerInvitation) {}
}
