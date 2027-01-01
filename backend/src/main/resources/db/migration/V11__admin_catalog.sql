-- Catálogo administrativo: operaciones de marcas y productos (ARCHITECTURE §3.3, §3.4, §7.1, §13.2).
-- Una empresa registrada requiere aprobación de plataforma antes de publicar productos.

-- Las instalaciones anteriores a #45 no validaban el estado de la marca. Cualquier valor
-- heredado que no pertenezca al ciclo de aprobación se normaliza a SUSPENDED para conservar
-- la compatibilidad antes de exigir la nueva restricción.
UPDATE brands
SET status = 'SUSPENDED'
WHERE status NOT IN ('PENDING_APPROVAL', 'ACTIVE', 'REJECTED', 'SUSPENDED');

ALTER TABLE brands
    ADD CONSTRAINT chk_brands_status
    CHECK (status IN ('PENDING_APPROVAL', 'ACTIVE', 'REJECTED', 'SUSPENDED'));

-- La aceptación de invitaciones resuelve la invitación por el hash del token.
CREATE INDEX idx_brand_invitations_token_hash ON brand_invitations (token_hash);
