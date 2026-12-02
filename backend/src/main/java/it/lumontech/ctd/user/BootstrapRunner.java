package it.lumontech.ctd.user;

import it.lumontech.ctd.common.AppProperties;
import it.lumontech.ctd.tenant.Tenant;
import it.lumontech.ctd.tenant.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import it.lumontech.ctd.knowledge.KnowledgeService;
import it.lumontech.ctd.tenant.TenantContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Al primo avvio crea il super admin e il tenant iniziale definiti in {@code app.bootstrap.*}. */
@Component
@org.springframework.core.annotation.Order(10)
public class BootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapRunner.class);

    private final AppUserRepository users;
    private final TenantRepository tenants;
    private final MembershipRepository memberships;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties props;
    private final KnowledgeService knowledge;
    private final TransactionTemplate tx;

    public BootstrapRunner(AppUserRepository users, TenantRepository tenants, MembershipRepository memberships,
                           PasswordEncoder passwordEncoder, AppProperties props, KnowledgeService knowledge,
                           PlatformTransactionManager tm) {
        this.knowledge = knowledge;
        this.tx = new TransactionTemplate(tm);
        this.users = users;
        this.tenants = tenants;
        this.memberships = memberships;
        this.passwordEncoder = passwordEncoder;
        this.props = props;
    }

    @Override
    public void run(ApplicationArguments args) {
        Tenant tenant = tx.execute(st -> createAdmin());
        if (tenant != null) {
            // la base di conoscenza del tenant iniziale parte con le note su CTD Centro Tessile Denim
            TenantContext.runAs(tenant.getId(), () -> {
                var r = knowledge.seed("Sistema");
                log.info("Base di conoscenza iniziale: {} note importate", r.created());
            });
        }
    }

    private Tenant createAdmin() {
        if (users.count() > 0) {
            return null;
        }
        AppProperties.Bootstrap b = props.bootstrap();
        AppUser admin = new AppUser(b.adminEmail(), "Amministratore", passwordEncoder.encode(b.adminPassword()));
        admin.setSuperAdmin(true);
        users.save(admin);
        Tenant tenant = tenants.findByCode(b.tenantCode())
                .orElseGet(() -> tenants.save(new Tenant(b.tenantCode(), b.tenantName())));
        memberships.save(new Membership(admin, tenant, TenantRole.OWNER));
        log.warn("Creato super admin '{}' sul tenant '{}': cambia subito la password.", b.adminEmail(), b.tenantCode());
        return tenant;
    }
}
