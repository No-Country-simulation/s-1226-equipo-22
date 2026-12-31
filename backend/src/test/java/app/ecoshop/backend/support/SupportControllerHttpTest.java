package app.ecoshop.backend.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import java.util.List;
import org.mockito.ArgumentCaptor;

import app.ecoshop.backend.error.GlobalExceptionHandler;
import app.ecoshop.backend.error.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = SupportController.class)
@Import({RequestIdFilter.class, GlobalExceptionHandler.class})
class SupportControllerHttpTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SupportService service;

    @Test
    void administrativeRequestListDisablesHttpCaching() throws Exception {
        when(service.list()).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/admin/support-requests"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void malformedJsonReturnsTheCommonInvalidRequestEnvelope() throws Exception {
        mockMvc.perform(post("/api/v1/support/requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":"))
                .andExpect(status().isBadRequest())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.error.message").value("Invalid JSON."))
                .andExpect(jsonPath("$.error.request_id").exists());
    }

    @Test
    void usesLastForwardedIpForSupportRateLimits() throws Exception {
        when(service.submit(any(), anyString())).thenReturn(UUID.randomUUID());

        mockMvc.perform(post("/api/v1/support/requests")
                        .header("X-Forwarded-For", "spoofed-client, 198.51.100.24")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ana\",\"email\":\"ana@example.com\",\"message\":\"Hola\"}"))
                .andExpect(status().isCreated());

        ArgumentCaptor<String> ip = ArgumentCaptor.forClass(String.class);
        verify(service).submit(any(), ip.capture());
        org.assertj.core.api.Assertions.assertThat(ip.getValue()).isEqualTo("198.51.100.24");
    }
}
