-- Integridad del catálogo administrativo (#45): invariantes de marca y producto protegidas en
-- la base de datos frente a operaciones concurrentes (ARCHITECTURE §7.1, §13.2, §13.3).

-- Una sola marca por cuenta: la pertenencia se resuelve por brand_members y ownBrand() exige
-- exactamente una fila. El índice único por user_id hace que la comprobación y la inserción de
-- membresías (registro y aceptación de invitaciones) sean atómicas: en una carrera de dos
-- aceptaciones/registros simultáneos, solo una transacción confirma la membresía.
-- Si existen membresías históricas en varias marcas, se conserva la más antigua (created_at;
-- desempate por id) y se quitan las restantes antes de crear el índice único. No se eliminan
-- marcas, productos, certificaciones ni pedidos asociados a esas marcas.
WITH ranked_memberships AS (
    SELECT id, row_number() OVER (PARTITION BY user_id ORDER BY created_at, id) AS membership_rank
    FROM brand_members
)
DELETE FROM brand_members m
USING ranked_memberships r
WHERE m.id = r.id AND r.membership_rank > 1;

CREATE UNIQUE INDEX uq_brand_members_user_id ON brand_members (user_id);

-- Cada token de invitación identifica una única invitación. El índice de búsqueda por hash pasa
-- a ser único para reforzar la integridad del contrato de aceptación.
DROP INDEX idx_brand_invitations_token_hash;
CREATE UNIQUE INDEX idx_brand_invitations_token_hash ON brand_invitations (token_hash);
