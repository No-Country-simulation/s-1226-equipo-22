-- Integridad del catálogo administrativo (#45): invariantes de marca y producto protegidas en
-- la base de datos frente a operaciones concurrentes (ARCHITECTURE §7.1, §13.2, §13.3).

-- Una sola marca por cuenta: la pertenencia se resuelve por brand_members y ownBrand() exige
-- exactamente una fila. El índice único por user_id hace que la comprobación y la inserción de
-- membresías (registro y aceptación de invitaciones) sean atómicas: en una carrera de dos
-- aceptaciones/registros simultáneos, solo una transacción confirma la membresía.
-- Se prioriza OWNER y luego la membresía más antigua (created_at; desempate por id). Si esa
-- selección quitara el último OWNER de alguna marca, la migración falla sin borrar membresías:
-- el equipo debe resolver el conflicto antes de volver a desplegar.
DO $$
DECLARE
    ownerless_brands text;
BEGIN
    WITH ranked_memberships AS (
        SELECT id, brand_id, role,
               row_number() OVER (
                   PARTITION BY user_id
                   ORDER BY (role = 'OWNER') DESC, created_at, id
               ) AS membership_rank
        FROM brand_members
    ),
    existing_owner_brands AS (
        SELECT DISTINCT brand_id FROM brand_members WHERE role = 'OWNER'
    ),
    retained_owner_brands AS (
        SELECT DISTINCT brand_id
        FROM ranked_memberships
        WHERE membership_rank = 1 AND role = 'OWNER'
    )
    SELECT string_agg(existing.brand_id::text, ', ' ORDER BY existing.brand_id::text)
    INTO ownerless_brands
    FROM existing_owner_brands existing
    WHERE NOT EXISTS (
        SELECT 1 FROM retained_owner_brands retained WHERE retained.brand_id = existing.brand_id
    );

    IF ownerless_brands IS NOT NULL THEN
        RAISE EXCEPTION 'V12 would remove the last OWNER from brand(s): %. Resolve owner memberships and retry.',
            ownerless_brands;
    END IF;
END $$;

WITH ranked_memberships AS (
    SELECT id,
           row_number() OVER (
               PARTITION BY user_id
               ORDER BY (role = 'OWNER') DESC, created_at, id
           ) AS membership_rank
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
