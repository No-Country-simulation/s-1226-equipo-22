package app.ecoshop.backend.inventory;

import app.ecoshop.backend.security.CurrentUserProvider;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/brand/skus")
public class BrandStockController {
    private final BrandStockService stock;
    private final CurrentUserProvider currentUser;

    public BrandStockController(BrandStockService stock, CurrentUserProvider currentUser) {
        this.stock = stock;
        this.currentUser = currentUser;
    }

    public record Adjustment(@NotNull @Min(0) Integer stockOnHand) {}

    @PatchMapping("/{id}/stock")
    public InventoryService.Stock adjust(@PathVariable UUID id, @Valid @RequestBody Adjustment request) {
        return stock.adjust(currentUser.requireCurrentUser(), id, request.stockOnHand());
    }
}
