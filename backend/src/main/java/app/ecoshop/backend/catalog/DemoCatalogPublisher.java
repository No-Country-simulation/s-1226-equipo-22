package app.ecoshop.backend.catalog;

import app.ecoshop.backend.config.DemoProperties;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Publicación explícita del fixture local después de cargarlo por SQL. */
@Service
public class DemoCatalogPublisher {
    private static final List<String> SLUGS = List.of(
            "botella-pp-reutilizable-750", "botella-pp-virgen-750", "bolsa-pp-reutilizable",
            "manta-textil-reciclada", "envase-cuidado-personal-vidrio", "recipiente-cocina-vidrio");
    private final JdbcTemplate db;
    private final ProductPublicationService publication;
    private final DemoProperties demo;

    public DemoCatalogPublisher(JdbcTemplate db, ProductPublicationService publication, DemoProperties demo) {
        this.db = db;
        this.publication = publication;
        this.demo = demo;
    }

    @Transactional
    public void publish() {
        if (!"MX".equals(demo.country()) || !"MXN".equals(demo.currency()))
            throw new IllegalStateException("El catálogo demo requiere MX/MXN");
        List<UUID> ids = db.query("""
                select p.id from products p join brands b on b.id = p.brand_id
                where b.slug = 'agua-viva' and p.slug in (?, ?, ?, ?, ?, ?) order by p.id
                """, (rs, row) -> rs.getObject(1, UUID.class), SLUGS.toArray());
        if (ids.size() != SLUGS.size())
            throw new IllegalStateException("No están los seis productos de Agua Viva");
        ids.forEach(publication::publish);
    }

}
