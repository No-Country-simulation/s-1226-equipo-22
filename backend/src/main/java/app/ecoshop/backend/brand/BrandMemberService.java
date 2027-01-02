package app.ecoshop.backend.brand;

import app.ecoshop.backend.audit.AuditService;
import app.ecoshop.backend.brand.BrandModels.InvitationAcceptance;
import app.ecoshop.backend.brand.BrandModels.InvitationCreate;
import app.ecoshop.backend.brand.BrandModels.InvitationView;
import app.ecoshop.backend.brand.BrandModels.MemberView;
import app.ecoshop.backend.brand.BrandModels.MembersView;
import app.ecoshop.backend.common.UuidV7;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.identity.UserService;
import app.ecoshop.backend.security.CurrentUser;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Miembros e invitaciones de marca (ARCHITECTURE §13.3). El propietario invita y cualquier
 * persona autenticada con el correo invitado acepta. Solo se persiste el hash del token; el
 * valor en claro se devuelve una vez porque la demo no tiene correo transaccional.
 *
 * <p>Política de una sola marca por cuenta: {@link BrandAccess#ownBrand} resuelve la marca del
 * BRAND_ADMIN por pertenencia, por lo que se rechaza la aceptación cuando la cuenta ya pertenece
 * a otra marca. Es coherente con {@link BrandProfileService#register}, que impide un segundo registro.
 */
@Service
public class BrandMemberService {

    private static final Set<String> ROLES = Set.of("OWNER", "MANAGER");
    private static final Duration INVITATION_TTL = Duration.ofDays(7);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final JdbcTemplate db;
    private final BrandAccess access;
    private final UserService users;
    private final AuditService audit;

    public BrandMemberService(JdbcTemplate db, BrandAccess access, UserService users, AuditService audit) {
        this.db = db;
        this.access = access;
        this.users = users;
        this.audit = audit;
    }

    @Transactional
    public InvitationView invite(CurrentUser current, InvitationCreate request) {
        User user = access.user(current);
        UUID brandId = access.ownBrand(user);
        String role = db.queryForObject(
                "select role from brand_members where brand_id = ? and user_id = ?", String.class, brandId, user.id());
        if (!"OWNER".equals(role)) throw BrandAccess.denied();
        if (request == null) throw BrandAccess.invalid("La solicitud es obligatoria.");
        return issue(brandId, request.email(), request.role());
    }

    /** Crea la invitación y devuelve el token en claro una única vez (usado por el propietario y la plataforma). */
    @Transactional
    public InvitationView issue(UUID brandId, String email, String role) {
        if (blank(email) || !email.trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
            throw BrandAccess.invalid("El correo de la invitación no es válido.");
        if (blank(role) || !ROLES.contains(role.toUpperCase()))
            throw BrandAccess.invalid("El rol debe ser OWNER o MANAGER.");
        String normalizedEmail = email.trim().toLowerCase();
        String requestedRole = role.toUpperCase();
        List<String> existingRoles = db.query("""
                select m.role from brand_members m join users u on u.id = m.user_id
                where m.brand_id = ? and lower(u.email) = ? order by m.created_at, m.id
                """, (rs, n) -> rs.getString("role"), brandId, normalizedEmail);
        boolean isManagerPromotion = existingRoles.size() == 1
                && "MANAGER".equals(existingRoles.getFirst()) && "OWNER".equals(requestedRole);
        if (!existingRoles.isEmpty() && !isManagerPromotion)
            throw BrandAccess.invalidBrandState("Esa persona ya es miembro de la marca.");
        String token = newToken();
        UUID id = UuidV7.generate();
        Instant expiresAt = Instant.now().plus(INVITATION_TTL);
        db.update("""
                insert into brand_invitations (id, brand_id, email, role, token_hash, expires_at)
                values (?, ?, ?, ?, ?, ?)
                """, id, brandId, normalizedEmail, requestedRole, sha256(token), Timestamp.from(expiresAt));
        return new InvitationView(id, normalizedEmail, requestedRole, token, expiresAt);
    }

    @Transactional(readOnly = true)
    public MembersView members(CurrentUser current) {
        UUID brandId = access.ownBrand(access.user(current));
        List<MemberView> members = db.query("""
                select m.id, m.user_id, u.email, u.display_name, m.role, m.created_at
                from brand_members m join users u on u.id = m.user_id
                where m.brand_id = ? order by m.created_at, m.id
                """, (rs, n) -> new MemberView(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getString("email"), rs.getString("display_name"), rs.getString("role"),
                instant(rs.getObject("created_at", OffsetDateTime.class))), brandId);
        List<InvitationView> invitations = db.query("""
                select id, email, role, expires_at from brand_invitations
                where brand_id = ? and accepted_at is null order by created_at, id
                """, (rs, n) -> new InvitationView(rs.getObject("id", UUID.class), rs.getString("email"),
                rs.getString("role"), null, instant(rs.getObject("expires_at", OffsetDateTime.class))), brandId);
        return new MembersView(members, invitations);
    }

    @Transactional
    public InvitationAcceptance accept(CurrentUser current, String token) {
        User user = users.ensureProfile(current);
        if (blank(token)) throw BrandAccess.invitationNotFound();
        // Lock the single-use invitation until its membership insert and accepted_at update commit;
        // another account presenting the same token then observes the accepted state.
        List<InvitationRow> rows = db.query("""
                select id, brand_id, email, role, expires_at, accepted_at
                from brand_invitations where token_hash = ? for update
                """, (rs, n) -> new InvitationRow(rs.getObject("id", UUID.class),
                rs.getObject("brand_id", UUID.class), rs.getString("email"), rs.getString("role"),
                rs.getObject("expires_at", OffsetDateTime.class), rs.getTimestamp("accepted_at")),
                sha256(token));
        if (rows.isEmpty()) throw BrandAccess.invitationNotFound();
        InvitationRow invitation = rows.getFirst();
        if (invitation.acceptedAt() != null)
            throw BrandAccess.invalidBrandState("La invitación ya fue aceptada.");
        Instant expiresAt = invitation.expiresAt() == null ? null : invitation.expiresAt().toInstant();
        if (expiresAt != null && expiresAt.isBefore(Instant.now()))
            throw BrandAccess.invalidBrandState("La invitación expiró.");
        if (user.email() == null || !user.email().equalsIgnoreCase(invitation.email()))
            throw BrandAccess.invitationEmailMismatch();
        // La única marca por cuenta se garantiza con el índice único de brand_members(user_id).
        int inserted = db.update("""
                insert into brand_members (id, brand_id, user_id, role) values (?, ?, ?, ?)
                on conflict do nothing
                """, UuidV7.generate(), invitation.brandId(), user.id(), invitation.role());
        String effectiveRole = invitation.role();
        if (inserted == 0) {
            List<MemberRow> memberships = db.query("""
                    select brand_id, role from brand_members where user_id = ? for update
                    """, (rs, n) -> new MemberRow(rs.getObject("brand_id", UUID.class), rs.getString("role")),
                    user.id());
            if (memberships.isEmpty() || !memberships.getFirst().brandId().equals(invitation.brandId()))
                throw BrandAccess.invalidBrandState("La cuenta ya pertenece a otra marca.");

            String currentRole = memberships.getFirst().role();
            if ("OWNER".equals(currentRole) && "MANAGER".equals(invitation.role()))
                throw BrandAccess.invalidBrandState("Una invitación MANAGER no puede degradar a un OWNER.");
            if ("MANAGER".equals(currentRole) && "OWNER".equals(invitation.role())) {
                db.update("update brand_members set role = 'OWNER' where user_id = ? and brand_id = ?",
                        user.id(), invitation.brandId());
                audit.record(user.id(), "BRAND_MEMBER_ROLE_CHANGED", "BRAND", invitation.brandId(),
                        Map.of("from", currentRole, "to", "OWNER"));
                effectiveRole = "OWNER";
            } else {
                effectiveRole = currentRole;
            }
        }
        db.update("update brand_invitations set accepted_at = now() where id = ?", invitation.id());
        audit.record(user.id(), "INVITATION_ACCEPTED", "BRAND", invitation.brandId(), Map.of("role", effectiveRole));
        return new InvitationAcceptance(invitation.brandId(), effectiveRole);
    }

    private record InvitationRow(UUID id, UUID brandId, String email, String role, OffsetDateTime expiresAt,
            Timestamp acceptedAt) {}
    private record MemberRow(UUID brandId, String role) {}

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return ENCODER.encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
