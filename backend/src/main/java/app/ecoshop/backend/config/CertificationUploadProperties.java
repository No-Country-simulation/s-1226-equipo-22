package app.ecoshop.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties(prefix = "ecoshop.certification.upload")
public record CertificationUploadProperties(DataSize maxFileSize) {}
