package app.ecoshop.backend.catalog;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ecoshop.catalog")
public class CatalogProperties {
    private String buildKey = "";

    public String buildKey() {
        return buildKey;
    }

    public void setBuildKey(String buildKey) {
        this.buildKey = buildKey == null ? "" : buildKey;
    }

    @Override
    public String toString() {
        return "CatalogProperties[buildKeyConfigured=" + !buildKey.isBlank() + "]";
    }
}
