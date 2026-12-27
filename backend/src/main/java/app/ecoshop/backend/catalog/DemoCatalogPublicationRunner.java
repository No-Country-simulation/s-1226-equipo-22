package app.ecoshop.backend.catalog;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "ecoshop.demo.publish-catalog", havingValue = "true")
public class DemoCatalogPublicationRunner implements ApplicationRunner {
    private static final System.Logger LOG = System.getLogger(DemoCatalogPublicationRunner.class.getName());
    private final DemoCatalogPublisher publisher;

    public DemoCatalogPublicationRunner(DemoCatalogPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void run(org.springframework.boot.ApplicationArguments args) {
        publisher.publish();
        LOG.log(System.Logger.Level.INFO, "Catálogo demo publicado correctamente.");
    }
}
