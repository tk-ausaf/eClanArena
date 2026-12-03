package com.eclanarena.auth;

import com.eclanarena.common.Repos;
import com.eclanarena.config.AppProperties;
import com.eclanarena.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Locale;

/**
 * The single super admin comes from SUPER_ADMIN_USERNAME. No endpoint can grant the role. Sign-up, Google sign-in
 * and username changes all refuse that username, so the only way to get the account is for this bootstrap to
 * create it (from the super_admin_password secret), which marks it with {@code superAdminAccount}. On every start
 * the role goes to that marked account only and is removed from anyone else. An account that merely holds the
 * username (for example one registered before this rule existed) is never promoted.
 */
@Component
public class SuperAdminBootstrap {
    private static final Logger log = LoggerFactory.getLogger(SuperAdminBootstrap.class);

    private final Repos.UserRepo users;
    private final AppProperties props;
    private final PasswordEncoder encoder;

    public SuperAdminBootstrap(Repos.UserRepo users, AppProperties props, PasswordEncoder encoder) {
        this.users = users;
        this.props = props;
        this.encoder = encoder;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(10)
    public void apply() {
        String username = props.superAdmin().username();
        if (username == null || username.isBlank()) {
            log.warn("SUPER_ADMIN_USERNAME is not set; no super admin exists.");
            return;
        }
        String lower = username.toLowerCase(Locale.ROOT);
        User admin = users.findByUsernameLower(lower).orElse(null);
        if (admin == null && props.superAdmin().password() != null && !props.superAdmin().password().isBlank()) {
            admin = new User();
            admin.username = username;
            admin.usernameLower = lower;
            admin.displayName = username;
            String email = props.superAdmin().email();
            if (email != null && !email.isBlank()) {
                admin.email = email;
                admin.emailLower = email.toLowerCase(Locale.ROOT);
                admin.emailVerified = true;
            }
            admin.passwordHash = encoder.encode(props.superAdmin().password());
            admin.profileCompleted = true;
            admin.createdAt = Instant.now();
            admin.superAdminAccount = true;
            log.info("Created super admin account '{}'", username);
        }
        if (admin != null && !admin.superAdminAccount) {
            log.error("An account named '{}' exists but was not created by the super admin bootstrap. It will not get "
                    + "the SUPER_ADMIN role. Rename or remove that account, or choose another SUPER_ADMIN_USERNAME.", username);
            admin = null;
        }
        String keepId = admin == null ? null : admin.id;
        for (User u : users.findByGlobalRole("SUPER_ADMIN")) {
            if (keepId == null || !u.id.equals(keepId)) {
                u.globalRole = "PLAYER";
                users.save(u);
            }
        }
        if (admin != null) {
            admin.globalRole = "SUPER_ADMIN";
            users.save(admin);
        } else if (props.superAdmin().password() == null || props.superAdmin().password().isBlank()) {
            log.warn("Super admin '{}' has no account. Put a password in secrets/super_admin_password and restart the "
                    + "API to create it.", username);
        }
    }
}
