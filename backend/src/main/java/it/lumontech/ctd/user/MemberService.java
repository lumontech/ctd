package it.lumontech.ctd.user;

import it.lumontech.ctd.common.AppProperties;
import it.lumontech.ctd.common.BusinessException;
import it.lumontech.ctd.common.NotFoundException;
import it.lumontech.ctd.mail.MailService;
import it.lumontech.ctd.security.CurrentUser;
import it.lumontech.ctd.tenant.Tenant;
import it.lumontech.ctd.tenant.TenantRepository;
import it.lumontech.ctd.user.UserDtos.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.List;
import java.util.UUID;

/** Gestione degli utenti del tenant corrente e dei tenant (super admin). */
@Service
public class MemberService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";

    private final AppUserRepository users;
    private final MembershipRepository memberships;
    private final TenantRepository tenants;
    private final PasswordEncoder passwordEncoder;
    private final MailService mail;
    private final AppProperties props;

    public MemberService(AppUserRepository users, MembershipRepository memberships, TenantRepository tenants,
                         PasswordEncoder passwordEncoder, MailService mail, AppProperties props) {
        this.users = users;
        this.memberships = memberships;
        this.tenants = tenants;
        this.passwordEncoder = passwordEncoder;
        this.mail = mail;
        this.props = props;
    }

    @Transactional(readOnly = true)
    public List<MemberView> list(UUID tenantId) {
        return memberships.findByTenantIdOrderByUserFullNameAsc(tenantId).stream().map(MemberView::of).toList();
    }

    @Transactional
    public MemberView add(CurrentUser actor, AddMemberRequest req) {
        if (req.role() == TenantRole.OWNER && actor.role() != TenantRole.OWNER) {
            throw new BusinessException("Solo un OWNER può nominare altri OWNER");
        }
        Tenant tenant = tenants.findById(actor.tenantId()).orElseThrow(() -> new NotFoundException("Tenant non trovato"));
        Membership m = addMembership(tenant, req.email(), req.fullName(), req.role(), actor.fullName());
        return MemberView.of(m);
    }

    @Transactional
    public MemberView updateRole(CurrentUser actor, UUID membershipId, TenantRole role) {
        Membership m = inCurrentTenant(actor, membershipId);
        if ((role == TenantRole.OWNER || m.getRole() == TenantRole.OWNER) && actor.role() != TenantRole.OWNER) {
            throw new BusinessException("Solo un OWNER può modificare il ruolo OWNER");
        }
        if (m.getRole() == TenantRole.OWNER && role != TenantRole.OWNER
                && memberships.countByTenantIdAndRole(actor.tenantId(), TenantRole.OWNER) <= 1) {
            throw new BusinessException("Il tenant deve avere almeno un OWNER");
        }
        m.setRole(role);
        return MemberView.of(m);
    }

    @Transactional
    public void remove(CurrentUser actor, UUID membershipId) {
        Membership m = inCurrentTenant(actor, membershipId);
        if (m.getRole() == TenantRole.OWNER) {
            if (actor.role() != TenantRole.OWNER) {
                throw new BusinessException("Solo un OWNER può rimuovere un OWNER");
            }
            if (memberships.countByTenantIdAndRole(actor.tenantId(), TenantRole.OWNER) <= 1) {
                throw new BusinessException("Il tenant deve avere almeno un OWNER");
            }
        }
        memberships.delete(m);
    }

    @Transactional(readOnly = true)
    public TenantView currentTenant(UUID tenantId) {
        return view(tenants.findById(tenantId).orElseThrow(() -> new NotFoundException("Tenant non trovato")));
    }

    @Transactional
    public TenantView renameTenant(UUID tenantId, String name) {
        Tenant t = tenants.findById(tenantId).orElseThrow(() -> new NotFoundException("Tenant non trovato"));
        t.setName(name.trim());
        return view(t);
    }

    // ---- super admin ----

    @Transactional(readOnly = true)
    public List<TenantView> allTenants() {
        return tenants.findAll().stream().map(this::view).toList();
    }

    @Transactional
    public TenantView createTenant(CreateTenantRequest req, String actorName) {
        if (tenants.existsByCode(req.code())) {
            throw new BusinessException("Codice tenant già in uso");
        }
        Tenant t = tenants.save(new Tenant(req.code(), req.name().trim()));
        addMembership(t, req.ownerEmail(), req.ownerName(), TenantRole.OWNER, actorName);
        return view(t);
    }

    @Transactional
    public TenantView setTenantActive(UUID id, boolean active) {
        Tenant t = tenants.findById(id).orElseThrow(() -> new NotFoundException("Tenant non trovato"));
        t.setActive(active);
        return view(t);
    }

    /** Crea l'utente se non esiste (password temporanea inviata via email) e lo associa al tenant. */
    Membership addMembership(Tenant tenant, String email, String fullName, TenantRole role, String invitedBy) {
        String normalized = email.trim().toLowerCase();
        AppUser user = users.findByEmailIgnoreCase(normalized).orElse(null);
        String tempPassword = null;
        if (user == null) {
            tempPassword = randomPassword();
            String name = fullName == null || fullName.isBlank() ? normalized : fullName.trim();
            user = users.save(new AppUser(normalized, name, passwordEncoder.encode(tempPassword)));
        } else if (memberships.findByUserIdAndTenantId(user.getId(), tenant.getId()).isPresent()) {
            throw new BusinessException("L'utente fa già parte di questo tenant");
        }
        Membership m = memberships.save(new Membership(user, tenant, role));
        sendInvite(user, tenant, role, invitedBy, tempPassword);
        return m;
    }

    private void sendInvite(AppUser user, Tenant tenant, TenantRole role, String invitedBy, String tempPassword) {
        StringBuilder body = new StringBuilder()
                .append("<p>Ciao ").append(MailService.escape(user.getFullName())).append(",</p>")
                .append("<p>").append(MailService.escape(invitedBy)).append(" ti ha aggiunto a <b>")
                .append(MailService.escape(tenant.getName())).append("</b> con ruolo <b>").append(role).append("</b>.</p>");
        if (tempPassword != null) {
            body.append("<p>Accedi con la tua email e la password temporanea <code>")
                    .append(tempPassword).append("</code>, poi cambiala dal profilo.</p>");
        }
        body.append("<p><a href=\"").append(props.publicUrl()).append("\">Apri l'applicazione</a></p>");
        mail.send(user.getEmail(), "Invito a " + tenant.getName(), body.toString());
    }

    private Membership inCurrentTenant(CurrentUser actor, UUID membershipId) {
        Membership m = memberships.findById(membershipId).orElseThrow(() -> new NotFoundException("Membro non trovato"));
        if (!m.getTenant().getId().equals(actor.tenantId())) {
            throw new NotFoundException("Membro non trovato");
        }
        return m;
    }

    private TenantView view(Tenant t) {
        long count = memberships.findByTenantIdOrderByUserFullNameAsc(t.getId()).size();
        return new TenantView(t.getId(), t.getCode(), t.getName(), t.isActive(), t.getCreatedAt(), count);
    }

    static String randomPassword() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
