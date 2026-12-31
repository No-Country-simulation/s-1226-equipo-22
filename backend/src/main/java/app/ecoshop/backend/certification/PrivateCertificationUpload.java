package app.ecoshop.backend.certification;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.config.CertificationUploadProperties;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;

@Component
public class PrivateCertificationUpload {
    public record Stored(String id, String path) {}
    private record UploadResult(@com.fasterxml.jackson.annotation.JsonProperty("fileId") String fileId,
            @com.fasterxml.jackson.annotation.JsonProperty("filePath") String filePath) {}
    private final String key;
    private final long maxBytes;
    private final RestClient client;
    public PrivateCertificationUpload(RestClient.Builder builder, @Value("${IMAGEKIT_PRIVATE_KEY:}") String key,
            CertificationUploadProperties uploadProperties) {
        this.key = key; this.maxBytes = uploadProperties.maxFileSize().toBytes();
        this.client = builder.baseUrl("https://upload.imagekit.io").build();
    }
    public Stored store(UUID brand, MultipartFile file) {
        if (key == null || key.isBlank()) throw unavailable();
        if (file.getSize() > maxBytes || file.getSize() <= 0) throw new ApiException(ErrorCode.INVALID_REQUEST,
                HttpStatus.BAD_REQUEST, "Invalid document size.");
        try {
            byte[] bytes = file.getBytes();
            String extension = extension(bytes);
            if (extension == null) throw new ApiException(ErrorCode.INVALID_REQUEST, HttpStatus.BAD_REQUEST,
                    "Unsupported document format.");
            var form = new LinkedMultiValueMap<String, Object>();
            form.add("file", new ByteArrayResource(bytes) {
                @Override public String getFilename() { return "certificate." + extension; }
            });
            form.add("fileName", "certificate-" + UUID.randomUUID() + "." + extension);
            form.add("folder", "/certifications/" + brand);
            form.add("isPrivateFile", "true");
            String auth = Base64.getEncoder().encodeToString((key + ":").getBytes(StandardCharsets.UTF_8));
            UploadResult result = client.post().uri("/api/v1/files/upload")
                .header("Authorization", "Basic " + auth).contentType(MediaType.MULTIPART_FORM_DATA)
                .body(form).retrieve().body(UploadResult.class);
            if (result == null || result.fileId() == null || result.filePath() == null
                    || !result.filePath().startsWith("/certifications/" + brand + "/")) throw unavailable();
            return new Stored(result.fileId(), result.filePath());
        } catch (java.io.IOException | RestClientException ex) { throw unavailable(); }
    }
    private String extension(byte[] bytes) {
        if (bytes.length >= 5 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D'
                && bytes[3] == 'F' && bytes[4] == '-') return "pdf";
        if (bytes.length >= 8 && bytes[0] == (byte) 0x89 && bytes[1] == 'P' && bytes[2] == 'N'
                && bytes[3] == 'G' && bytes[4] == 13 && bytes[5] == 10 && bytes[6] == 26 && bytes[7] == 10) return "png";
        if (bytes.length >= 3 && bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xd8
                && bytes[2] == (byte) 0xff) return "jpg";
        return null;
    }
    private ApiException unavailable() {
        return new ApiException(ErrorCode.SERVICE_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE, "Private upload unavailable.");
    }
}
