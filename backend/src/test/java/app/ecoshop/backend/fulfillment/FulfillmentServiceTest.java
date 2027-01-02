package app.ecoshop.backend.fulfillment;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.identity.UserRepository;
import app.ecoshop.backend.security.CurrentUser;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class FulfillmentServiceTest {
    @Test
    void onlyForwardTransitionsAreAllowed() {
        assertTrue(FulfillmentService.allowed("PENDING", "PROCESSING"));
        assertTrue(FulfillmentService.allowed("PROCESSING", "SHIPPED"));
        assertTrue(FulfillmentService.allowed("SHIPPED", "DELIVERED"));
        for (String from : new String[]{"PENDING", "PROCESSING", "SHIPPED", "DELIVERED", "CANCELLED"}) {
            for (String to : new String[]{"PENDING", "PROCESSING", "SHIPPED", "DELIVERED", "CANCELLED"}) {
                boolean valid = (from.equals("PENDING") && to.equals("PROCESSING"))
                        || (from.equals("PROCESSING") && to.equals("SHIPPED"))
                        || (from.equals("SHIPPED") && to.equals("DELIVERED"));
                assertEquals(valid, FulfillmentService.allowed(from, to), from + " -> " + to);
            }
        }
        assertFalse(FulfillmentService.allowed(null, "PROCESSING"));
        assertFalse(FulfillmentService.allowed("PENDING", null));
    }

    @Test
    void unknownIdentityCannotReadOrModifyShipments() {
        var identity = mock(CurrentUserProvider.class);
        var users = mock(UserRepository.class);
        var db = mock(JdbcTemplate.class);
        var audit = mock(AuditService.class);
        when(identity.requireCurrentUser()).thenReturn(new CurrentUser("subject", null, false));
        when(users.findByAuthSubject("subject")).thenReturn(Optional.empty());
        var service = new FulfillmentService(identity, users, db, audit);
        assertThrows(ApiException.class, service::list);
        assertThrows(ApiException.class, () -> service.update(java.util.UUID.randomUUID(),
                new FulfillmentService.Update("PROCESSING", null)));
        verifyNoInteractions(db, audit);
    }
}
