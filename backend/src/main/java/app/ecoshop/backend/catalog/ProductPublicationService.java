package app.ecoshop.backend.catalog;

import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.impact.ImpactService;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Transición de negocio compartida por la publicación del catálogo. */
@Service
public class ProductPublicationService {
    private final JdbcTemplate db;
    private final ImpactService impact;
    private final DemoProperties demo;

    public ProductPublicationService(JdbcTemplate db, ImpactService impact, DemoProperties demo) {
        this.db = db;
        this.impact = impact;
        this.demo = demo;
    }

    @Transactional
    public void publish(UUID id) {
        // Factor locks precede product locks, matching activation's lock order.
        impact.lockActiveVersion();
        List<String> states = db.query("""
                select p.status from products p join brands b on b.id = p.brand_id
                where p.id = ? and b.status = 'ACTIVE' for update of p
                """, (rs, row) -> rs.getString(1), id);
        if (states.size() != 1 || !List.of("DRAFT", "ACTIVE").contains(states.getFirst()))
            throw new IllegalStateException("El producto no está disponible para publicación: " + id);

        Boolean ready = db.queryForObject("""
                select exists (
                    select 1 from products p
                    join product_skus s on s.product_id = p.id and s.active
                    join product_prices pr on pr.sku_id = s.id and pr.country = ? and pr.currency = ?
                    join shipping_rates sr on sr.brand_id = p.brand_id and sr.country = pr.country
                    where p.id = ? and exists (
                        select 1 from product_images i where i.product_id = p.id
                        and btrim(i.alt) <> '' and btrim(i.file_path) <> ''
                    )
                )
                """, Boolean.class, demo.country(), demo.currency(), id);
        if (!Boolean.TRUE.equals(ready))
            throw new IllegalStateException("Faltan imagen, SKU, precio o envío para publicar: " + id);

        // Una recarga conserva el impacto existente. Los productos activos antiguos
        // sin impacto se completan mediante el único escritor autorizado.
        boolean hasImpact = Boolean.TRUE.equals(db.queryForObject("""
                select exists (select 1 from product_impact where product_id = ? and country = ?)
                """, Boolean.class, id, demo.country()));
        if (states.getFirst().equals("DRAFT") || !hasImpact) {
            impact.publish(id, demo.country());
        }
        if (states.getFirst().equals("DRAFT")) {
            db.update("update products set status = 'ACTIVE' where id = ?", id);
        }
    }
}
