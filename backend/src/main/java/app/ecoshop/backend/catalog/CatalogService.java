package app.ecoshop.backend.catalog;

import app.ecoshop.backend.config.DemoProperties;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class CatalogService {
    private final CatalogRepository repository;
    private final DemoProperties demo;
    private final BuildKeyVerifier buildKeys;

    public CatalogService(CatalogRepository repository, DemoProperties demo, BuildKeyVerifier buildKeys) {
        this.repository = repository;
        this.demo = demo;
        this.buildKeys = buildKeys;
    }

    public CatalogModels.Page list(String country, String category, String material, String origin,
                                   String brand, String impactLevel, String q, String sort, int page, int size) {
        String enabled = country(country);
        if (page < 0 || page > 1_000_000 || size < 1 || size > 48
                || sort == null || !Set.of("name_asc", "price_asc", "price_desc", "impact_asc").contains(sort)
                || !validFilter(category) || !validFilter(material) || !validFilter(brand)
                || (origin != null && !origin.matches("[A-Z]{2}"))
                || (q != null && q.length() > 100)
                || (impactLevel != null && !Set.of("LOW_IMPACT", "MEDIUM_IMPACT", "HIGH_IMPACT",
                        "NEUTRAL", "UNRATED").contains(impactLevel))) {
            throw invalid();
        }
        var result = repository.search(new CatalogRepository.Search(enabled, category, material, origin,
                brand, impactLevel, q, sort, page, size));
        return new CatalogModels.Page(result.ids().stream().map(id -> product(id, enabled)).toList(),
                page, size, result.total());
    }

    public CatalogModels.Product detail(String slug, String country) {
        String enabled = country(country);
        UUID id = repository.productId(slug, enabled).orElseThrow(CatalogService::productMissing);
        return product(id, enabled);
    }

    public List<CatalogModels.Product> alternatives(String slug, String country) {
        String enabled = country(country);
        UUID id = repository.productId(slug, enabled).orElseThrow(CatalogService::productMissing);
        return repository.alternatives(id, enabled).stream().map(other -> product(other, enabled)).toList();
    }

    public CatalogModels.BrandProfile brand(String slug) {
        return repository.brand(slug).orElseThrow(() ->
                new CatalogFailure(HttpStatus.NOT_FOUND, "BRAND_NOT_FOUND", "No se encontró la marca."));
    }

    public CatalogModels.Filters filters(String country) {
        return repository.filters(country(country));
    }

    public CatalogModels.Export export(String country, String buildKey) {
        buildKeys.require(buildKey);
        String enabled = country(country);
        var products = repository.exportProductIds(enabled).stream().map(id -> product(id, enabled)).toList();
        return new CatalogModels.Export(enabled, products, repository.exportBrands(enabled),
                repository.filters(enabled).categories());
    }

    public List<CatalogModels.LivePrice> prices(String country, List<UUID> ids) {
        String enabled = country(country);
        if (ids == null || ids.isEmpty() || ids.size() > 50 || ids.stream().anyMatch(id -> id == null)
                || ids.stream().distinct().count() != ids.size()) throw invalid();
        return repository.prices(ids, enabled);
    }

    private CatalogModels.Product product(UUID id, String country) {
        return repository.product(id, country).orElseThrow(CatalogService::productMissing);
    }

    private String country(String requested) {
        if (requested == null) return demo.country();
        if (!requested.equals(demo.country())) {
            throw new CatalogFailure(HttpStatus.UNPROCESSABLE_ENTITY, "COUNTRY_NOT_ENABLED",
                    "El país no está habilitado para la demo.");
        }
        return requested;
    }

    private static boolean validFilter(String value) {
        return value == null || value.matches("[A-Za-z0-9_-]{1,100}");
    }

    private static CatalogFailure invalid() {
        return new CatalogFailure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Los filtros de catálogo son inválidos.");
    }

    private static CatalogFailure productMissing() {
        return new CatalogFailure(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "No se encontró el producto.");
    }
}
