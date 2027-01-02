package app.ecoshop.backend.fulfillment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.security.CurrentUser;
import app.ecoshop.backend.security.CurrentUserProvider;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = {"ecoshop.demo.country=MX", "ecoshop.demo.currency=MXN"})
@Testcontainers(disabledWithoutDocker = true)
class FulfillmentIntegrationTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");
    @Autowired JdbcTemplate db;
    @Autowired FulfillmentService service;
    @MockitoBean CurrentUserProvider identity;
    UUID own;
    UUID other;
    UUID order;

    @BeforeEach
    void seed() {
        String suffix = UUID.randomUUID().toString();
        UUID user = UUID.randomUUID(), brand = UUID.randomUUID(), foreign = UUID.randomUUID();
        own = UUID.randomUUID(); other = UUID.randomUUID(); order = UUID.randomUUID();
        db.update("INSERT INTO users(id,auth_subject,email) VALUES (?,?,?)", user, suffix, suffix + "@example.invalid");
        db.update("INSERT INTO brands(id,slug,name,status) VALUES (?,?,?,'ACTIVE')", brand, "a-" + suffix, "A");
        db.update("INSERT INTO brands(id,slug,name,status) VALUES (?,?,?,'ACTIVE')", foreign, "b-" + suffix, "B");
        db.update("INSERT INTO brand_members(id,brand_id,user_id,role) VALUES (?,?,?,'OWNER')",
                UUID.randomUUID(), brand, user);
        db.update("""
                INSERT INTO orders(id,order_number,user_id,country,currency,status,items_total,shipping_address)
                VALUES (?,?,?,'MX','MXN','PAID',0,'{}'::jsonb)
                """, order, suffix, user);
        db.update("INSERT INTO order_fulfillments(id,order_id,brand_id,status) VALUES (?,?,?,'PENDING')",
                own, order, brand);
        db.update("INSERT INTO order_fulfillments(id,order_id,brand_id,status) VALUES (?,?,?,'PENDING')",
                other, order, foreign);
        when(identity.requireCurrentUser()).thenReturn(new CurrentUser(suffix, null, false));
    }

    @Test
    void restrictsReadsAndUpdatesToMembershipAndValidTransitions() {
        assertThat(service.list()).extracting(o -> o.fulfillment().id()).containsExactly(own);
        assertThatThrownBy(() -> service.update(other, new FulfillmentService.Update("PROCESSING", null)))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.update(own, new FulfillmentService.Update("SHIPPED", null)))
                .isInstanceOf(ApiException.class);
        assertThat(service.update(own, new FulfillmentService.Update("PROCESSING", null)).status()).isEqualTo("PROCESSING");
        assertThat(service.update(own, new FulfillmentService.Update("SHIPPED", "TRACK")).trackingCode()).isEqualTo("TRACK");
        assertThat(service.update(own, new FulfillmentService.Update("DELIVERED", null)).status()).isEqualTo("DELIVERED");
        assertThat(db.queryForObject("SELECT status FROM order_fulfillments WHERE id=?", String.class, other))
                .isEqualTo("PENDING");
    }

    @Test
    void refundedOrderCannotBeChanged() {
        db.update("UPDATE orders SET status='REFUNDED' WHERE id=?", order);
        assertThatThrownBy(() -> service.update(own, new FulfillmentService.Update("PROCESSING", null)))
                .isInstanceOf(ApiException.class);
        assertThat(db.queryForObject("SELECT status FROM order_fulfillments WHERE id=?", String.class, own))
                .isEqualTo("PENDING");
    }
}
