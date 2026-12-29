package app.ecoshop.backend.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tareas de mantenimiento periódicas de la puerta del agente (ARCHITECTURE §15.6, §18.1). Sin ellas,
 * {@code agent_interactions} y {@code agent_rate_limit_counters} crecerían de forma indefinida:
 * la primera porque las interacciones solo se conservan 30 días, y la segunda porque genera claves
 * nuevas por sesión e IP en cada ventana horaria.
 */
@Component
public class AgentRetentionScheduler {

    private static final Logger log = LoggerFactory.getLogger(AgentRetentionScheduler.class);

    private final AgentInteractionRepository interactions;
    private final AgentRateLimiter rateLimiter;

    public AgentRetentionScheduler(AgentInteractionRepository interactions, AgentRateLimiter rateLimiter) {
        this.interactions = interactions;
        this.rateLimiter = rateLimiter;
    }

    /**
     * Purga diaria a las 03:15 UTC: elimina las interacciones con más de 30 días y los cubos de
     * límites con ventanas vencidas. Se conservan 48 horas de ventanas, suficiente para que los
     * límites horario y diario sigan funcionando.
     */
    @Scheduled(cron = "0 15 3 * * *")
    public void purgeExpiredData() {
        int interactionsRemoved = interactions.purgeExpired();
        int windowsRemoved = rateLimiter.purgeExpiredWindows();
        log.info("Retención del agente: {} interacciones y {} ventanas de límites purgadas",
                interactionsRemoved, windowsRemoved);
    }
}
