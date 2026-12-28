package app.ecoshop.backend.catalog;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.error.GlobalExceptionHandler;
import app.ecoshop.backend.error.RequestIdFilter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = CatalogController.class)
@Import({RequestIdFilter.class, GlobalExceptionHandler.class, CatalogErrorHandler.class,
        CatalogService.class, BuildKeyVerifier.class})
@EnableConfigurationProperties({CatalogProperties.class, DemoProperties.class})
@TestPropertySource(properties = {
        "ecoshop.catalog.build-key=test-build-key",
        "ecoshop.demo.country=MX",
        "ecoshop.demo.currency=MXN"
})
class CatalogControllerTest {
    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private CatalogRepository repository;

    @Test
    void missingAndWrongBuildKeysShareTheSameUnauthorizedEnvelope() throws Exception {
        var missing = mockMvc.perform(get("/api/v1/catalog/export")).andReturn();
        var wrong = mockMvc.perform(get("/api/v1/catalog/export").header("X-Build-Key", "wrong-key")).andReturn();

        for (var response : List.of(missing.getResponse(), wrong.getResponse())) {
            org.assertj.core.api.Assertions.assertThat(response.getStatus()).isEqualTo(401);
            org.assertj.core.api.Assertions.assertThat(response.getContentAsString())
                    .contains("UNAUTHORIZED")
                    .contains("No autorizado.")
                    .doesNotContain("test-build-key")
                    .doesNotContain("wrong-key")
                    .doesNotContain("X-Build-Key");
        }
        org.assertj.core.api.Assertions.assertThat(jsonCode(missing)).isEqualTo(jsonCode(wrong));
    }

    @Test
    void authorizedExportReturnsThePublicCatalog() throws Exception {
        when(repository.exportProductIds("MX")).thenReturn(List.of());
        when(repository.exportBrands("MX")).thenReturn(List.of());
        when(repository.filters("MX")).thenReturn(new CatalogModels.Filters(
                List.of(), List.of(), List.of(), List.of(), List.of()));

        mockMvc.perform(get("/api/v1/catalog/export").header("X-Build-Key", "test-build-key"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.country").value("MX"))
                .andExpect(jsonPath("$.products").isArray())
                .andExpect(jsonPath("$.brands").isArray())
                .andExpect(jsonPath("$.categories").isArray())
                .andExpect(jsonPath("$.products").isEmpty());
    }

    @Test
    void malformedCatalogParametersUseTheCommonErrorEnvelope() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/prices").param("country", "MX").param("ids", "not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.error.request_id").exists());
        mockMvc.perform(get("/api/v1/catalog/prices"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        mockMvc.perform(get("/api/v1/catalog/products").param("page", "no"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }

    @Test
    void disabledCountryAndInvalidFiltersUseTheCatalogContract() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/filters").param("country", "AR"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("COUNTRY_NOT_ENABLED"))
                .andExpect(jsonPath("$.error.request_id").exists());
        mockMvc.perform(get("/api/v1/catalog/products").param("page_size", "49"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        mockMvc.perform(get("/api/v1/catalog/export").param("country", "AR").header("X-Build-Key", "test-build-key"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("COUNTRY_NOT_ENABLED"));
    }

    private static String jsonCode(org.springframework.test.web.servlet.MvcResult result) throws Exception {
        return result.getResponse().getContentAsString().replaceAll("\"request_id\":\"[^\"]*\"", "\"request_id\":\"\"");
    }
}
