package app.ecoshop.backend.inventory;

import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.security.CurrentUser;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BrandStockService {
    private final JdbcTemplate db;
    private final AuditService audit;

    public BrandStockService(JdbcTemplate db, AuditService audit) {
        this.db = db;
        this.audit = audit;
    }

    @Transactional
    public InventoryService.Stock adjust(CurrentUser actor, UUID sku, int onHand) {
        if (onHand < 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, HttpStatus.BAD_REQUEST, "El stock debe ser no negativo.");
        }
        UUID user = db.query("""
                select id from users where auth_subject = ? and deleted_at is null
                """, (rs, n) -> rs.getObject(1, UUID.class), actor.subject())
                .stream().findFirst().orElseThrow(BrandStockService::forbidden);
        var current = db.query("""
                select s.stock_on_hand, s.stock_reserved from product_skus s
                join products p on p.id = s.product_id where s.id = ?
                and (exists (select 1 from users u where u.id = ? and u.is_platform_admin)
                  or exists (select 1 from brand_members m where m.user_id = ? and m.brand_id = p.brand_id))
                for update of s
                """, (rs, n) -> new InventoryService.Stock(rs.getInt(1), rs.getInt(2),
                        rs.getInt(1) - rs.getInt(2)), sku, user, user)
                .stream().findFirst().orElseThrow(InventoryService::missing);
        if (onHand < current.stockReserved()) {
            throw new ApiException(ErrorCode.STOCK_BELOW_RESERVED, HttpStatus.CONFLICT,
                    "El stock no puede ser inferior a las reservas existentes.");
        }
        if (onHand != current.stockOnHand()) {
            db.update("update product_skus set stock_on_hand = ? where id = ?", onHand, sku);
            audit.record(user, "STOCK_ADJUSTED", "SKU", sku,
                    Map.of("previous_stock_on_hand", current.stockOnHand(), "stock_on_hand", onHand));
        }
        return new InventoryService.Stock(onHand, current.stockReserved(), onHand - current.stockReserved());
    }

    private static ApiException forbidden() {
        return new ApiException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "No se permite esta operación.");
    }
}
