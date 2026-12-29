package app.ecoshop.backend.agent;

/**
 * Estado final del chat (ARCHITECTURE §8). Es autoridad del Backend y determina el handoff.
 */
public enum ChatStatus {
    ANSWERED,
    NEEDS_HUMAN,
    FALLBACK
}
