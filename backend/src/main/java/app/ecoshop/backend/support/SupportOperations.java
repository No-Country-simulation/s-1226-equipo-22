package app.ecoshop.backend.support;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SupportOperations {
    private static final Logger log = LoggerFactory.getLogger(SupportOperations.class);
    private final JdbcTemplate db;
    private final EmailJSEmailAdapter adapter;
    private final SupportAuthorization authorization;
    public SupportOperations(JdbcTemplate db, EmailJSEmailAdapter adapter, SupportAuthorization authorization) {
        this.db = db; this.adapter = adapter; this.authorization = authorization;
    }
    public Map<String, Object> health() {
        authorization.requireAdmin();
        var result = new LinkedHashMap<String, Object>();
        result.put("database", "UP");
        result.put("email_configured", adapter.configured());
        result.put("pending", count("select count(*) from email_outbox where status='PENDING'"));
        result.put("failed", count("select count(*) from email_outbox where status='FAILED'"));
        result.put("oldest_pending_seconds", count("select coalesce(extract(epoch from now()-min(created_at)),0)::bigint from email_outbox where status='PENDING'"));
        result.put("active_leases", count("select count(*) from email_outbox where lease_until > now()"));
        result.put("open_over_seven_days", count("select count(*) from support_requests where status='OPEN' and created_at < now()-interval '7 days'"));
        return result;
    }
    private long count(String sql) { return db.queryForObject(sql, Long.class); }
    @Scheduled(fixedDelay = 60000)
    public void alerts() {
        try {
            long old = count("select count(*) from support_requests where status='OPEN' and created_at < now()-interval '7 days'");
            long failed = count("select count(*) from email_outbox where status='FAILED'");
            if (old > 0 || failed > 0) log.warn("Alerta soporte solicitudes_abiertas_antiguas={} correos_fallidos={}", old, failed);
            long backlog = count("select count(*) from email_outbox where status='PENDING' and created_at < now()-interval '1 hour'");
            if (backlog > 0) log.warn("Alerta de cola correos_pendientes_antiguos={}", backlog);
        } catch (RuntimeException ex) { log.warn("No se pudieron consultar métricas de soporte"); }
    }
    @Scheduled(cron = "0 15 2 * * *", zone = "UTC")
    @Transactional
    public void purge() {
        db.update("delete from support_requests where status='CLOSED' and closed_at < now()-interval '90 days'");
        db.update("delete from email_outbox where (status='SENT' and sent_at < now()-interval '30 days') or (status='FAILED' and failed_at < now()-interval '30 days')");
        db.update("delete from support_rate_limits where window_start < now()-interval '48 hours'");
    }
}
