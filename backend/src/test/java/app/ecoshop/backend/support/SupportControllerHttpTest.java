package app.ecoshop.backend.support;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

class SupportControllerHttpTest {
    @Test
    void administrativeRequestListDisablesHttpCaching() throws Exception {
        var service = mock(SupportService.class);
        when(service.list()).thenReturn(List.of());
        var mockMvc = MockMvcBuilders.standaloneSetup(new SupportController(service, new ObjectMapper())).build();

        mockMvc.perform(get("/api/v1/admin/support-requests"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
    }
}
