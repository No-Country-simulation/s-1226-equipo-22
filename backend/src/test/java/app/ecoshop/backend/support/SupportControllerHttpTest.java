package app.ecoshop.backend.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
}
