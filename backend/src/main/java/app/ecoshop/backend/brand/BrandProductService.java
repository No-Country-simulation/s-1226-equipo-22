package app.ecoshop.backend.brand;

import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.brand.BrandModels.ImageInput;
import app.ecoshop.backend.brand.BrandModels.ImageView;
import app.ecoshop.backend.brand.BrandModels.ImpactInputs;
import app.ecoshop.backend.brand.BrandModels.MaterialInput;
import app.ecoshop.backend.brand.BrandModels.MaterialView;
import app.ecoshop.backend.brand.BrandModels.PriceInput;
import app.ecoshop.backend.brand.BrandModels.PriceView;
import app.ecoshop.backend.brand.BrandModels.ProductCreate;
import app.ecoshop.backend.brand.BrandModels.ProductUpdate;
import app.ecoshop.backend.brand.BrandModels.ProductView;
import app.ecoshop.backend.brand.BrandModels.SkuCreate;
import app.ecoshop.backend.brand.BrandModels.SkuUpdate;
import app.ecoshop.backend.brand.BrandModels.SkuView;
import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.impact.ImpactService;
import app.ecoshop.backend.security.CurrentUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Operaciones administrativas de productos de marca (ARCHITECTURE §3.3, §7.1, §9.1).
 * El BRAND_ADMIN opera solo sobre su marca; el PLATFORM_ADMIN puede operar sobre cualquier
 * producto. La publicación reutiliza {@link ImpactService} como único escritor del impacto.
 */
@Service
public class BrandProductService {

    private static final Set<String> EDITABLE_STATES = Set.of("DRAFT", "ARCHIVED");
    private static final Set<String> PUBLISHABLE_STATES = Set.of("DRAFT", "ACTIVE");
    private static final Set<String> TRANSPORT_MODES = Set.of("ROAD", "SEA", "AIR", "RAIL");
    private static final String PRODUCT_COLUMNS = """
            id, brand_id, category_id, slug, name, description, status, origin_country, transport_mode,
            no_packaging, declared_footprint_kg_co2e, created_at, updated_at
            """;

    private final JdbcTemplate db;
    private final BrandAccess access;
    private final ImpactService impact;
    private final AuditService audit;
    private final DemoProperties demo;
    private final ObjectMapper json;

    public BrandProductService(JdbcTemplate db, BrandAccess access, ImpactService impact, AuditService audit,
            DemoProperties demo, ObjectMapper json) {
        this.db = db;
        this.access = access;
        this.impact = impact;
        this.audit = audit;
        this.demo = demo;
        this.json = json;
    }

    // Consultas

    @Transactional(readOnly = true)
    public List<ProductView> list(CurrentUser current, String status) {
        User user = access.user(current);
        UUID brandId = access.ownBrand(user);
        return listByBrand(brandId, status);
    }

    @Transactional(readOnly = true)
    public List<ProductView> listForAdmin(CurrentUser current, UUID brandId, String status) {
        access.admin(access.user(current));
        return listByBrand(brandId, status);
    }

    @Transactional(readOnly = true)
    public ProductView get(CurrentUser current, UUID productId) {
        User user = access.user(current);
        access.productBrand(user, productId);
        return load(productId);
    }

    private List<ProductView> listByBrand(UUID brandId, String status) {
        if (status != null && !status.isBlank() && !PUBLISHABLE_STATES.contains(status) && !status.equals("ARCHIVED"))
            throw BrandAccess.invalid("status is invalid.");
        String sql = "select " + PRODUCT_COLUMNS + " from products where brand_id = ?"
                + (status == null || status.isBlank() ? "" : " and status = ?")
                + " order by created_at desc, id";
        List<UUID> ids = status == null || status.isBlank()
                ? db.query(sql, (rs, n) -> rs.getObject("id", UUID.class), brandId)
                : db.query(sql, (rs, n) -> rs.getObject("id", UUID.class), brandId, status.toUpperCase());
        return ids.stream().map(this::load).toList();
    }

    // Productos

    @Transactional
    public ProductView create(CurrentUser current, ProductCreate request) {
        User user = access.user(current);
        return create(access.ownBrand(user), request);
    }

    @Transactional
    public ProductView create(UUID brandId, ProductCreate request) {
        requireBrand(brandId);
        if (request == null || blank(request.name())) throw BrandAccess.invalid("El nombre es obligatorio.");
        if (request.categoryId() == null || !exists("categories", request.categoryId()))
            throw BrandAccess.invalid("La categoría no es válida.");
        String slug = resolveProductSlug(request.slug(), request.name());
        UUID id = UuidV7.generate();
        db.update("""
                insert into products (id, brand_id, category_id, slug, name, description, status)
                values (?, ?, ?, ?, ?, ?, 'DRAFT')
                """, id, brandId, request.categoryId(), slug, request.name().trim(), trimToNull(request.description()));
        return load(id);
    }

    @Transactional
    public ProductView update(CurrentUser current, UUID productId, ProductUpdate request) {
        User user = access.user(current);
        access.productBrand(user, productId);
        String status = lockStatus(productId);
        requireEditable(status, "El producto activo debe archivarse antes de editarse.");
        if (request == null) throw BrandAccess.invalid("La solicitud es obligatoria.");
        if (request.name() != null && blank(request.name())) throw BrandAccess.invalid("El nombre no puede estar vacío.");
        if (request.categoryId() != null && !exists("categories", request.categoryId()))
            throw BrandAccess.invalid("La categoría no es válida.");
        db.update("""
                update products set name = coalesce(?, name), description = coalesce(?, description),
                category_id = coalesce(?, category_id) where id = ?
                """, request.name() == null ? null : request.name().trim(),
                request.description() == null ? null : trimToNull(request.description()),
                request.categoryId(), productId);
        return load(productId);
    }

    @Transactional
    public void delete(CurrentUser current, UUID productId) {
        User user = access.user(current);
        UUID brandId = access.productBrand(user, productId);
        String status = lockStatus(productId);
        if (!"DRAFT".equals(status))
            throw BrandAccess.invalidProductState("Solo los borradores se pueden eliminar.");
        Integer references = db.queryForObject(
                "select count(*) from order_items where product_id = ?", Integer.class, productId);
        if (references != null && references > 0) {
            throw new ApiException(ErrorCode.INVALID_PRODUCT_STATE, HttpStatus.CONFLICT,
                    "El producto tiene pedidos asociados y no se puede eliminar.",
                    List.of(detail("orders", references)));
        }
        db.update("delete from product_certifications where product_id = ?", productId);
        db.update("delete from product_impact where product_id = ?", productId);
        db.update("delete from product_images where product_id = ?", productId);
        db.update("delete from product_materials where product_id = ?", productId);
        db.update("delete from product_prices where sku_id in (select id from product_skus where product_id = ?)",
                productId);
        db.update("delete from product_skus where product_id = ?", productId);
        db.update("delete from products where id = ?", productId);
        audit.record(user.id(), "PRODUCT_DELETED", "PRODUCT", productId, Map.of("brand_id", brandId.toString()));
    }

    @Transactional
    public ProductView setImpactInputs(CurrentUser current, UUID productId, ImpactInputs request) {
        User user = access.user(current);
        access.productBrand(user, productId);
        requireEditable(lockStatus(productId), "El producto activo debe archivarse antes de editar sus insumos.");
        validateImpactInputs(request);
        boolean noPackaging = Boolean.TRUE.equals(request.noPackaging());
        db.update("""
                update products set origin_country = ?, transport_mode = ?, no_packaging = ?,
                declared_footprint_kg_co2e = ? where id = ?
                """, request.originCountry().trim().toUpperCase(), request.transportMode(), noPackaging,
                request.declaredFootprintKgCo2e(), productId);
        db.update("delete from product_materials where product_id = ?", productId);
        insertMaterials(productId, request.materials(), false);
        insertMaterials(productId, request.packaging(), true);
        return load(productId);
    }

    @Transactional
    public ProductView replaceImages(CurrentUser current, UUID productId, List<ImageInput> images) {
        User user = access.user(current);
        access.productBrand(user, productId);
        String status = lockStatus(productId);
        if (images == null) throw BrandAccess.invalid("La lista de imágenes es obligatoria.");
        for (ImageInput image : images) {
            if (image == null || blank(image.fileId()) || blank(image.filePath()) || blank(image.alt()))
                throw BrandAccess.invalid("Cada imagen requiere file_id, file_path y alt.");
        }
        db.update("delete from product_images where product_id = ?", productId);
        int position = 0;
        for (ImageInput image : images) {
            db.update("""
                    insert into product_images (id, product_id, file_id, file_path, width, height, alt, position)
                    values (?, ?, ?, ?, ?, ?, ?, ?)
                    """, UuidV7.generate(), productId, image.fileId().trim(), image.filePath().trim(),
                    image.width(), image.height(), image.alt().trim(),
                    image.position() == null ? position : image.position());
            position++;
        }
        requirePublishedContent(productId, status);
        return load(productId);
    }

    // SKUs, atributos y precios

    @Transactional
    public SkuView createSku(CurrentUser current, UUID productId, SkuCreate request) {
        User user = access.user(current);
        access.productBrand(user, productId);
        lockStatus(productId);
        if (request == null || blank(request.skuCode())) throw BrandAccess.invalid("El sku_code es obligatorio.");
        String skuCode = request.skuCode().trim();
        if (Boolean.TRUE.equals(db.queryForObject(
                "select exists (select 1 from product_skus where sku_code = ?)", Boolean.class, skuCode)))
            throw BrandAccess.skuCodeExists();
        int stock = request.stockOnHand() == null ? 0 : request.stockOnHand();
        if (stock < 0) throw BrandAccess.invalid("El stock no puede ser negativo.");
        List<PriceInput> prices = validatePrices(request.prices());
        UUID skuId = UuidV7.generate();
        db.update("""
                insert into product_skus (id, product_id, sku_code, attributes, stock_on_hand, active)
                values (?, ?, ?, ?::jsonb, ?, ?)
                """, skuId, productId, skuCode, attributesJson(request.attributes()), stock,
                request.active() == null || request.active());
        insertPrices(skuId, prices);
        return loadSku(skuId);
    }

    @Transactional
    public SkuView updateSku(CurrentUser current, UUID skuId, SkuUpdate request) {
        User user = access.user(current);
        access.skuBrand(user, skuId);
        if (request == null) throw BrandAccess.invalid("La solicitud es obligatoria.");
        UUID productId = skuProductId(skuId);
        String status = lockStatus(productId);
        db.update("""
                update product_skus set attributes = coalesce(?::jsonb, attributes),
                active = coalesce(?, active) where id = ?
                """, request.attributes() == null ? null : attributesJson(request.attributes()),
                request.active(), skuId);
        requirePublishedContent(productId, status);
        return loadSku(skuId);
    }

    @Transactional
    public void deleteSku(CurrentUser current, UUID skuId) {
        User user = access.user(current);
        access.skuBrand(user, skuId);
        UUID productId = skuProductId(skuId);
        String status = lockStatus(productId);
        List<Map<String, Object>> references = new ArrayList<>();
        int orders = count("select count(*) from order_items where sku_id = ?", skuId);
        if (orders > 0) references.add(detail("orders", orders));
        int reservations = count("select count(*) from stock_reservations where sku_id = ?", skuId);
        if (reservations > 0) references.add(detail("reservations", reservations));
        if (!references.isEmpty())
            throw new ApiException(ErrorCode.INVALID_PRODUCT_STATE, HttpStatus.CONFLICT,
                    "El SKU tiene referencias y no se puede eliminar.", references);
        db.update("delete from product_prices where sku_id = ?", skuId);
        db.update("delete from product_skus where id = ?", skuId);
        requirePublishedContent(productId, status);
    }

    @Transactional
    public SkuView replacePrices(CurrentUser current, UUID skuId, List<PriceInput> prices) {
        User user = access.user(current);
        access.skuBrand(user, skuId);
        UUID productId = skuProductId(skuId);
        String status = lockStatus(productId);
        List<PriceInput> valid = validatePrices(prices);
        db.update("delete from product_prices where sku_id = ?", skuId);
        insertPrices(skuId, valid);
        requirePublishedContent(productId, status);
        return loadSku(skuId);
    }

    // Máquina de estados (ARCHITECTURE §7.1)

    @Transactional
    public ProductView publish(CurrentUser current, UUID productId) {
        User user = access.user(current);
        UUID brandId = access.productBrand(user, productId);
        // Orden de bloqueos: factores (origen del cálculo) -> marca -> producto. Se bloquea también
        // la marca para que la comprobación de marca ACTIVE y la publicación sean atómicas frente a
        // una suspensión/aprobación concurrente (ARCHITECTURE §7.1, §13.2).
        impact.lockActiveVersion();
        db.query("select id from brands where id = ? for update", (rs, n) -> rs.getObject(1, UUID.class), brandId);
        List<String[]> states = db.query("""
                select p.status, b.status from products p join brands b on b.id = p.brand_id
                where p.id = ? for update of p
                """, (rs, n) -> new String[] {rs.getString(1), rs.getString(2)}, productId);
        if (states.isEmpty()) throw BrandAccess.productNotFound();
        String productStatus = states.getFirst()[0];
        String brandStatus = states.getFirst()[1];

        List<Map<String, Object>> violations = new ArrayList<>();
        if (!PUBLISHABLE_STATES.contains(productStatus))
            violations.add(detail("status", "El producto no está en borrador ni activo."));
        if (!"ACTIVE".equals(brandStatus))
            violations.add(detail("brand_status", "La marca requiere aprobación de plataforma antes de publicar."));
        if (!hasPublishableImage(productId))
            violations.add(detail("images", "Se requiere al menos una imagen con texto alternativo."));
        if (!hasPublishableSku(productId))
            violations.add(detail("skus", "Se requiere al menos un SKU activo con precio en el país habilitado."));
        if (!Boolean.TRUE.equals(db.queryForObject(
                "select exists (select 1 from shipping_rates where brand_id = ? and country = ?)",
                Boolean.class, brandId, demo.country())))
            violations.add(detail("shipping_rates", "Falta la tarifa de envío de la marca para el país."));
        try {
            impact.preview(productId, demo.country());
        } catch (ApiException ex) {
            violations.add(detail("impact", ex.getMessage()));
        }
        if (!violations.isEmpty()) {
            throw new ApiException(ErrorCode.PRODUCT_VALIDATION_FAILED, HttpStatus.BAD_REQUEST,
                    "El producto no cumple las invariantes de publicación.", violations);
        }
        impact.publishIfChanged(productId, demo.country());
        if ("DRAFT".equals(productStatus)) {
            db.update("update products set status = 'ACTIVE' where id = ?", productId);
            audit.record(user.id(), "PRODUCT_PUBLISHED", "PRODUCT", productId, Map.of("brand_id", brandId.toString()));
        }
        return load(productId);
    }

    @Transactional
    public ProductView archive(CurrentUser current, UUID productId) {
        User user = access.user(current);
        UUID brandId = access.productBrand(user, productId);
        String status = lockStatus(productId);
        if (!PUBLISHABLE_STATES.contains(status))
            throw BrandAccess.invalidProductState("Solo un producto en borrador o activo se puede archivar.");
        db.update("update products set status = 'ARCHIVED' where id = ?", productId);
        audit.record(user.id(), "PRODUCT_ARCHIVED", "PRODUCT", productId, Map.of("brand_id", brandId.toString()));
        return load(productId);
    }

    @Transactional
    public ProductView reopen(CurrentUser current, UUID productId) {
        User user = access.user(current);
        UUID brandId = access.productBrand(user, productId);
        String status = lockStatus(productId);
        if (!"ARCHIVED".equals(status))
            throw BrandAccess.invalidProductState("Solo un producto archivado se puede reabrir.");
        db.update("update products set status = 'DRAFT' where id = ?", productId);
        audit.record(user.id(), "PRODUCT_REOPENED", "PRODUCT", productId, Map.of("brand_id", brandId.toString()));
        return load(productId);
    }

    // Carga de la vista

    private ProductView load(UUID productId) {
        List<ProductView> base = db.query("select " + PRODUCT_COLUMNS + " from products where id = ?",
                (rs, n) -> new ProductView(
                        rs.getObject("id", UUID.class), rs.getObject("brand_id", UUID.class),
                        rs.getObject("category_id", UUID.class), rs.getString("slug"), rs.getString("name"),
                        rs.getString("description"), rs.getString("status"), rs.getString("origin_country"),
                        rs.getString("transport_mode"), rs.getBoolean("no_packaging"),
                        decimal(rs.getBigDecimal("declared_footprint_kg_co2e"), 3), List.of(), List.of(), List.of(),
                        instant(rs.getObject("created_at", OffsetDateTime.class)),
                        instant(rs.getObject("updated_at", OffsetDateTime.class))),
                productId);
        if (base.isEmpty()) throw BrandAccess.productNotFound();
        ProductView product = base.getFirst();
        return new ProductView(product.id(), product.brandId(), product.categoryId(), product.slug(), product.name(),
                product.description(), product.status(), product.originCountry(), product.transportMode(),
                product.noPackaging(), product.declaredFootprintKgCo2e(), materials(productId), images(productId),
                skus(productId), product.createdAt(), product.updatedAt());
    }

    private List<MaterialView> materials(UUID productId) {
        return db.query("""
                select pm.material_code, m.name_es, pm.mass_kg, pm.is_packaging
                from product_materials pm join materials m on m.code = pm.material_code
                where pm.product_id = ? order by pm.is_packaging, pm.material_code
                """, (rs, n) -> new MaterialView(rs.getString("material_code"), rs.getString("name_es"),
                decimal(rs.getBigDecimal("mass_kg"), 3), rs.getBoolean("is_packaging")), productId);
    }

    private List<ImageView> images(UUID productId) {
        return db.query("""
                select id, file_id, file_path, width, height, alt, position from product_images
                where product_id = ? order by position, id
                """, (rs, n) -> new ImageView(rs.getObject("id", UUID.class), rs.getString("file_id"),
                rs.getString("file_path"), (Integer) rs.getObject("width"), (Integer) rs.getObject("height"),
                rs.getString("alt"), rs.getInt("position")), productId);
    }

    private List<SkuView> skus(UUID productId) {
        return db.query("""
                select id, sku_code, attributes::text as attributes, stock_on_hand, stock_reserved, active
                from product_skus where product_id = ? order by sku_code
                """, (rs, n) -> {
            int onHand = rs.getInt("stock_on_hand");
            int reserved = rs.getInt("stock_reserved");
            return new SkuView(rs.getObject("id", UUID.class), rs.getString("sku_code"),
                    readAttributes(rs.getString("attributes")), rs.getBoolean("active"), onHand, reserved,
                    onHand - reserved, List.of());
        }, productId).stream()
                .map(sku -> new SkuView(sku.id(), sku.skuCode(), sku.attributes(), sku.active(), sku.stockOnHand(),
                        sku.stockReserved(), sku.availableQuantity(), prices(sku.id())))
                .toList();
    }

    private SkuView loadSku(UUID skuId) {
        List<SkuView> skus = db.query("""
                select id, sku_code, attributes::text as attributes, stock_on_hand, stock_reserved, active
                from product_skus where id = ?
                """, (rs, n) -> {
            int onHand = rs.getInt("stock_on_hand");
            int reserved = rs.getInt("stock_reserved");
            return new SkuView(rs.getObject("id", UUID.class), rs.getString("sku_code"),
                    readAttributes(rs.getString("attributes")), rs.getBoolean("active"), onHand, reserved,
                    onHand - reserved, List.of());
        }, skuId);
        if (skus.isEmpty()) throw BrandAccess.skuNotFound();
        SkuView sku = skus.getFirst();
        return new SkuView(sku.id(), sku.skuCode(), sku.attributes(), sku.active(), sku.stockOnHand(),
                sku.stockReserved(), sku.availableQuantity(), prices(skuId));
    }

    private List<PriceView> prices(UUID skuId) {
        return db.query("select country, currency, amount from product_prices where sku_id = ? order by country",
                (rs, n) -> new PriceView(rs.getString("country"), rs.getString("currency"),
                        money(rs.getBigDecimal("amount"))), skuId);
    }

    // Validaciones y utilidades

    private void validateImpactInputs(ImpactInputs request) {
        if (request == null) throw BrandAccess.invalid("La declaración de insumos es obligatoria.");
        if (blank(request.originCountry()) || !request.originCountry().trim().matches("[A-Za-z]{2}"))
            throw BrandAccess.invalid("origin_country debe ser un código ISO 3166-1 alfa-2.");
        if (blank(request.transportMode()) || !TRANSPORT_MODES.contains(request.transportMode()))
            throw BrandAccess.invalid("transport_mode no es válido.");
        if (request.noPackaging() == null) throw BrandAccess.invalid("no_packaging es obligatorio.");
        if (request.materials() == null || request.materials().isEmpty())
            throw BrandAccess.invalid("Se requiere al menos un material.");
        boolean noPackaging = request.noPackaging();
        List<MaterialInput> packaging = request.packaging() == null ? List.of() : request.packaging();
        if (noPackaging && !packaging.isEmpty())
            throw BrandAccess.invalid("no_packaging = true no admite empaque.");
        if (!noPackaging && packaging.isEmpty())
            throw BrandAccess.invalid("Se requiere empaque salvo que no_packaging sea true.");
        validateMaterial(request.materials());
        validateMaterial(packaging);
        if (request.declaredFootprintKgCo2e() != null && request.declaredFootprintKgCo2e().signum() <= 0)
            throw BrandAccess.invalid("declared_footprint_kg_co2e debe ser positivo.");
    }

    private void validateMaterial(List<MaterialInput> entries) {
        for (MaterialInput entry : entries) {
            if (entry == null || blank(entry.materialCode()) || entry.massKg() == null)
                throw BrandAccess.invalid("Cada insumo requiere material_code y mass_kg.");
            if (entry.massKg().signum() <= 0 || entry.massKg().scale() > 3)
                throw BrandAccess.invalid("mass_kg debe ser positivo con hasta tres decimales.");
            if (!Boolean.TRUE.equals(db.queryForObject(
                    "select exists (select 1 from materials where code = ?)", Boolean.class, entry.materialCode())))
                throw BrandAccess.invalid("material_code desconocido: " + entry.materialCode());
        }
    }

    private List<PriceInput> validatePrices(List<PriceInput> prices) {
        List<PriceInput> result = new ArrayList<>();
        Set<String> countries = new LinkedHashSet<>();
        for (PriceInput price : prices == null ? List.<PriceInput>of() : prices) {
            if (price == null || blank(price.country()) || blank(price.currency()) || price.amount() == null)
                throw BrandAccess.invalid("Cada precio requiere country, currency y amount.");
            if (price.amount().signum() < 0) throw BrandAccess.invalid("amount no puede ser negativo.");
            String country = price.country().trim().toUpperCase();
            if (!countries.add(country)) throw BrandAccess.invalid("País duplicado en los precios: " + country);
            result.add(new PriceInput(country, price.currency().trim().toUpperCase(), price.amount()));
        }
        return result;
    }

    private void insertPrices(UUID skuId, List<PriceInput> prices) {
        for (PriceInput price : prices) {
            db.update("""
                    insert into product_prices (id, sku_id, country, currency, amount) values (?, ?, ?, ?, ?)
                    """, UuidV7.generate(), skuId, price.country(), price.currency(), price.amount());
        }
    }

    private void insertMaterials(UUID productId, List<MaterialInput> entries, boolean packaging) {
        for (MaterialInput entry : entries == null ? List.<MaterialInput>of() : entries) {
            db.update("""
                    insert into product_materials (id, product_id, material_code, mass_kg, is_packaging)
                    values (?, ?, ?, ?, ?)
                    """, UuidV7.generate(), productId, entry.materialCode().trim(), entry.massKg(), packaging);
        }
    }

    private String resolveProductSlug(String requested, String name) {
        if (requested != null && !requested.isBlank()) {
            String slug = Slugs.slugify(requested);
            if (slug.isEmpty()) throw BrandAccess.invalid("El slug no es válido.");
            if (productSlugExists(slug)) throw BrandAccess.slugExists();
            return slug;
        }
        String base = Slugs.slugify(name);
        if (base.isEmpty()) throw BrandAccess.invalid("El nombre no produce un slug válido.");
        if (!productSlugExists(base)) return base;
        for (int suffix = 2; suffix <= 50; suffix++) {
            String candidate = base + "-" + suffix;
            if (!productSlugExists(candidate)) return candidate;
        }
        throw BrandAccess.slugExists();
    }

    private String lockStatus(UUID productId) {
        return db.query("select status from products where id = ? for update",
                (rs, n) -> rs.getString(1), productId).stream().findFirst()
                .orElseThrow(BrandAccess::productNotFound);
    }

    private UUID skuProductId(UUID skuId) {
        List<UUID> ids = db.query("select product_id from product_skus where id = ?",
                (rs, n) -> rs.getObject(1, UUID.class), skuId);
        if (ids.isEmpty()) throw BrandAccess.skuNotFound();
        return ids.getFirst();
    }

    /**
     * Revalida las invariantes de publicación (§7.1) tras modificar SKUs, precios o imágenes cuando
     * el producto está ACTIVE: no se permite dejarlo sin imagen ni sin un SKU activo con precio para
     * el país habilitado, ya que en ese caso desaparecería del catálogo público sin archivarse.
     */
    private void requirePublishedContent(UUID productId, String status) {
        if (!"ACTIVE".equals(status)) return;
        List<Map<String, Object>> violations = new ArrayList<>();
        if (!hasPublishableImage(productId))
            violations.add(detail("images", "Un producto activo requiere al menos una imagen con texto alternativo."));
        if (!hasPublishableSku(productId))
            violations.add(detail("skus", "Un producto activo requiere al menos un SKU activo con precio en el país habilitado."));
        if (!violations.isEmpty())
            throw new ApiException(ErrorCode.PRODUCT_VALIDATION_FAILED, HttpStatus.BAD_REQUEST,
                    "La modificación dejaría un producto activo sin contenido publicable.", violations);
    }

    private boolean hasPublishableImage(UUID productId) {
        return Boolean.TRUE.equals(db.queryForObject("""
                select exists (select 1 from product_images
                where product_id = ? and btrim(alt) <> '' and btrim(file_path) <> '')
                """, Boolean.class, productId));
    }

    private boolean hasPublishableSku(UUID productId) {
        return Boolean.TRUE.equals(db.queryForObject("""
                select exists (select 1 from product_skus s join product_prices pr on pr.sku_id = s.id
                where s.product_id = ? and s.active and pr.country = ? and pr.currency = ?)
                """, Boolean.class, productId, demo.country(), demo.currency()));
    }

    private void requireEditable(String status, String message) {
        if (!EDITABLE_STATES.contains(status)) throw BrandAccess.invalidProductState(message);
    }

    private void requireBrand(UUID brandId) {
        if (brandId == null || !exists("brands", brandId)) throw BrandAccess.brandNotFound();
    }

    private boolean productSlugExists(String slug) {
        return Boolean.TRUE.equals(db.queryForObject(
                "select exists (select 1 from products where slug = ?)", Boolean.class, slug));
    }

    private boolean exists(String table, UUID id) {
        return Boolean.TRUE.equals(db.queryForObject(
                "select exists (select 1 from " + table + " where id = ?)", Boolean.class, id));
    }

    private int count(String sql, UUID id) {
        Integer value = db.queryForObject(sql, Integer.class, id);
        return value == null ? 0 : value;
    }

    private String attributesJson(Map<String, Object> attributes) {
        try {
            return json.writeValueAsString(attributes == null ? Map.of() : attributes);
        } catch (JacksonException ex) {
            throw new IllegalStateException("No se pudieron serializar los atributos.", ex);
        }
    }

    private Map<String, Object> readAttributes(String value) {
        try {
            return json.readValue(value, new TypeReference<Map<String, Object>>() {});
        } catch (JacksonException ex) {
            throw new IllegalStateException("No se pudieron leer los atributos.", ex);
        }
    }

    private static Map<String, Object> detail(String field, Object value) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("field", field);
        detail.put("message", value);
        return detail;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String money(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String decimal(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, RoundingMode.HALF_UP).toPlainString();
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
