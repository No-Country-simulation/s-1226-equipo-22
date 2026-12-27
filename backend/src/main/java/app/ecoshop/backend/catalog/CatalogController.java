package app.ecoshop.backend.catalog;

import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {
    private final CatalogService service;

    public CatalogController(CatalogService service) {
        this.service = service;
    }

    @GetMapping("/catalog/products")
    public CatalogModels.Page list(@RequestParam(required = false) String country,
                                   @RequestParam(required = false) String category,
                                   @RequestParam(required = false) String material,
                                   @RequestParam(required = false) String origin,
                                   @RequestParam(required = false) String brand,
                                   @RequestParam(name = "impact_level", required = false) String impactLevel,
                                   @RequestParam(required = false) String q,
                                   @RequestParam(defaultValue = "name_asc") String sort,
                                   @RequestParam(defaultValue = "0") int page,
                                   @RequestParam(name = "page_size", defaultValue = "24") int size) {
        return service.list(country, category, material, origin, brand, impactLevel, q, sort, page, size);
    }

    @GetMapping("/catalog/products/{slug}")
    public CatalogModels.Product detail(@PathVariable String slug, @RequestParam(required = false) String country) {
        return service.detail(slug, country);
    }

    @GetMapping("/catalog/products/{slug}/alternatives")
    public List<CatalogModels.Product> alternatives(@PathVariable String slug,
                                                     @RequestParam(required = false) String country) {
        return service.alternatives(slug, country);
    }

    @GetMapping("/catalog/filters")
    public CatalogModels.Filters filters(@RequestParam(required = false) String country) {
        return service.filters(country);
    }

    @GetMapping("/catalog/prices")
    public List<CatalogModels.LivePrice> prices(@RequestParam(required = false) String country,
                                               @RequestParam List<UUID> ids) {
        return service.prices(country, ids);
    }

    @GetMapping("/catalog/export")
    public List<CatalogModels.Product> export(@RequestParam(required = false) String country,
                                             @RequestHeader(name = "X-Build-Key", required = false) String key) {
        return service.export(country, key);
    }

    @GetMapping("/brands/{slug}")
    public CatalogModels.BrandProfile brand(@PathVariable String slug) {
        return service.brand(slug);
    }
}
