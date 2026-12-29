package app.ecoshop.backend.agent;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración de la puerta Backend del agente de IA (ARCHITECTURE §5, §18.1).
 * Los secretos se mantienen fuera de Git y nunca se registran en logs.
 */
@ConfigurationProperties(prefix = "ecoshop.agent")
public class AgentProperties {

    /** Base URL del IA Core (Render cuenta #2). El navegador nunca la conoce. */
    private String aiCoreUrl = "";
    /** Secreto compartido enviado como X-Internal-Key; coincide con INTERNAL_API_KEY del IA Core. */
    private String internalKey = "";
    /** Secreto de Cloudflare Turnstile para el endpoint siteverify. */
    private String turnstileSecret = "";
    /** Endpoint de verificación de Turnstile. */
    private String turnstileVerifyUrl = "https://challenges.cloudflare.com/turnstile/v0/siteverify";
    /** Secreto HMAC para firmar el session_token de 30 minutos. */
    private String sessionSecret = "";
    /** Vigencia del session_token en minutos (valor inicial 30). */
    private int sessionTtlMinutes = 30;
    /** Tope diario de mensajes del agente (valor inicial 500). */
    private int dailyLimit = 500;
    /** Límite de mensajes por hora por sesión (valor inicial 20). */
    private int sessionHourlyLimit = 20;
    /** Límite de mensajes por hora por IP (valor inicial 60). */
    private int ipHourlyLimit = 60;
    /** Timeout de cada intento Backend → IA Core en segundos (valor inicial 8). */
    private int attemptTimeoutSeconds = 8;
    /** Presupuesto total Backend → IA Core en segundos, incluido un reintento (valor inicial 18). */
    private int totalBudgetSeconds = 18;

    public String getAiCoreUrl() {
        return aiCoreUrl;
    }

    public void setAiCoreUrl(String aiCoreUrl) {
        this.aiCoreUrl = aiCoreUrl == null ? "" : aiCoreUrl;
    }

    public String getInternalKey() {
        return internalKey;
    }

    public void setInternalKey(String internalKey) {
        this.internalKey = internalKey == null ? "" : internalKey;
    }

    public String getTurnstileSecret() {
        return turnstileSecret;
    }

    public void setTurnstileSecret(String turnstileSecret) {
        this.turnstileSecret = turnstileSecret == null ? "" : turnstileSecret;
    }

    public String getTurnstileVerifyUrl() {
        return turnstileVerifyUrl;
    }

    public void setTurnstileVerifyUrl(String turnstileVerifyUrl) {
        this.turnstileVerifyUrl = turnstileVerifyUrl == null ? "" : turnstileVerifyUrl;
    }

    public String getSessionSecret() {
        return sessionSecret;
    }

    public void setSessionSecret(String sessionSecret) {
        this.sessionSecret = sessionSecret == null ? "" : sessionSecret;
    }

    public int getSessionTtlMinutes() {
        return sessionTtlMinutes;
    }

    public void setSessionTtlMinutes(int sessionTtlMinutes) {
        this.sessionTtlMinutes = sessionTtlMinutes;
    }

    public int getDailyLimit() {
        return dailyLimit;
    }

    public void setDailyLimit(int dailyLimit) {
        this.dailyLimit = dailyLimit;
    }

    public int getSessionHourlyLimit() {
        return sessionHourlyLimit;
    }

    public void setSessionHourlyLimit(int sessionHourlyLimit) {
        this.sessionHourlyLimit = sessionHourlyLimit;
    }

    public int getIpHourlyLimit() {
        return ipHourlyLimit;
    }

    public void setIpHourlyLimit(int ipHourlyLimit) {
        this.ipHourlyLimit = ipHourlyLimit;
    }

    public int getAttemptTimeoutSeconds() {
        return attemptTimeoutSeconds;
    }

    public void setAttemptTimeoutSeconds(int attemptTimeoutSeconds) {
        this.attemptTimeoutSeconds = attemptTimeoutSeconds;
    }

    public int getTotalBudgetSeconds() {
        return totalBudgetSeconds;
    }

    public void setTotalBudgetSeconds(int totalBudgetSeconds) {
        this.totalBudgetSeconds = totalBudgetSeconds;
    }

    @Override
    public String toString() {
        return "AgentProperties[aiCoreUrlConfigured=" + !aiCoreUrl.isBlank()
                + ", internalKeyConfigured=" + !internalKey.isBlank()
                + ", turnstileSecretConfigured=" + !turnstileSecret.isBlank()
                + ", sessionSecretConfigured=" + !sessionSecret.isBlank() + "]";
    }
}
