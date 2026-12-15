package app.ecoshop.backend.identity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Campos editables del perfil local (ARCHITECTURE §3.2).
 */
public record ProfileUpdateRequest(@NotBlank @Size(max = 120) String displayName) {}
