package app.ecoshop.backend.brand;

import app.ecoshop.backend.brand.BrandModels.ImagesRequest;
import app.ecoshop.backend.brand.BrandModels.ImpactInputs;
import app.ecoshop.backend.brand.BrandModels.PricesRequest;
import app.ecoshop.backend.brand.BrandModels.ProductCreate;
import app.ecoshop.backend.brand.BrandModels.ProductUpdate;
import app.ecoshop.backend.brand.BrandModels.ProductView;
import app.ecoshop.backend.brand.BrandModels.SkuCreate;
import app.ecoshop.backend.brand.BrandModels.SkuUpdate;
import app.ecoshop.backend.brand.BrandModels.SkuView;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * CRUD administrativo de productos de la marca (ARCHITECTURE §3.3, §7.1, §9.1, §11.4, §14).
 * El ámbito de marca se resuelve por pertenencia; la plataforma puede operar sobre cualquier marca.
 */
@RestController
@RequestMapping("/api/v1/brand")
public class BrandProductController {

    private final BrandProductService products;
    private final CurrentUserProvider currentUser;

    public BrandProductController(BrandProductService products, CurrentUserProvider currentUser) {
        this.products = products;
        this.currentUser = currentUser;
    }

    @GetMapping("/products")
    public List<ProductView> list(@RequestParam(required = false) String status) {
        return products.list(currentUser.requireCurrentUser(), status);
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductView create(@RequestBody ProductCreate request) {
        return products.create(currentUser.requireCurrentUser(), request);
    }

    @GetMapping("/products/{id}")
    public ProductView get(@PathVariable UUID id) {
        return products.get(currentUser.requireCurrentUser(), id);
    }

    @PatchMapping("/products/{id}")
    public ProductView update(@PathVariable UUID id, @RequestBody ProductUpdate request) {
        return products.update(currentUser.requireCurrentUser(), id, request);
    }

    @DeleteMapping("/products/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        products.delete(currentUser.requireCurrentUser(), id);
    }

    @PutMapping("/products/{id}/impact-inputs")
    public ProductView setImpactInputs(@PathVariable UUID id, @RequestBody ImpactInputs request) {
        return products.setImpactInputs(currentUser.requireCurrentUser(), id, request);
    }

    @PutMapping("/products/{id}/images")
    public ProductView replaceImages(@PathVariable UUID id, @RequestBody ImagesRequest request) {
        var current = currentUser.requireCurrentUser();
        return products.replaceImages(current, id, request == null ? null : request.images());
    }

    @PostMapping("/products/{id}/publish")
    public ProductView publish(@PathVariable UUID id) {
        return products.publish(currentUser.requireCurrentUser(), id);
    }

    @PostMapping("/products/{id}/archive")
    public ProductView archive(@PathVariable UUID id) {
        return products.archive(currentUser.requireCurrentUser(), id);
    }

    @PostMapping("/products/{id}/reopen")
    public ProductView reopen(@PathVariable UUID id) {
        return products.reopen(currentUser.requireCurrentUser(), id);
    }

    @PostMapping("/products/{id}/skus")
    @ResponseStatus(HttpStatus.CREATED)
    public SkuView createSku(@PathVariable UUID id, @RequestBody SkuCreate request) {
        return products.createSku(currentUser.requireCurrentUser(), id, request);
    }

    @PatchMapping("/skus/{id}")
    public SkuView updateSku(@PathVariable UUID id, @RequestBody SkuUpdate request) {
        return products.updateSku(currentUser.requireCurrentUser(), id, request);
    }

    @DeleteMapping("/skus/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSku(@PathVariable UUID id) {
        products.deleteSku(currentUser.requireCurrentUser(), id);
    }

    @PutMapping("/skus/{id}/prices")
    public SkuView replacePrices(@PathVariable UUID id, @RequestBody PricesRequest request) {
        var current = currentUser.requireCurrentUser();
        return products.replacePrices(current, id, request == null ? null : request.prices());
    }
}
