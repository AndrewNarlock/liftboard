package com.liftboard.auth.service;

import com.liftboard.auth.domain.StaffRole;
import com.liftboard.auth.service.StaffDirectory.StaffGrant;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Grants or revokes a staff role once at startup, then lets the process end. Switched on by the
 * {@code staff} profile; never active in the API or worker. See docs/runbooks/moderation.md.
 *
 * <p>Set {@code liftboard.staff.grant=<username>} (with {@code liftboard.staff.role}, default
 * {@code MODERATOR}) or {@code liftboard.staff.revoke=<username>}. A grant prints the new TOTP
 * secret once, for the staff member to add to an authenticator app; it is stored only encrypted.
 */
@Component
@ConditionalOnProperty(name = "liftboard.staff.command", havingValue = "true")
public class StaffCommandRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StaffCommandRunner.class);

    private final StaffDirectory directory;
    private final Environment environment;

    /**
     * Creates the runner.
     *
     * @param directory grants and revokes
     * @param environment where the command's settings come from
     */
    public StaffCommandRunner(StaffDirectory directory, Environment environment) {
        this.directory = directory;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        String grant = environment.getProperty("liftboard.staff.grant", "").strip();
        String revoke = environment.getProperty("liftboard.staff.revoke", "").strip();
        if (grant.isEmpty() == revoke.isEmpty()) {
            throw new IllegalArgumentException(
                    "Set exactly one of liftboard.staff.grant=<username> or liftboard.staff.revoke=<username>.");
        }
        if (!revoke.isEmpty()) {
            boolean removed = directory.revoke(revoke);
            log.info(removed ? "{} is no longer staff." : "{} was not staff; nothing changed.", revoke);
            return;
        }
        StaffRole role = StaffRole.valueOf(
                environment.getProperty("liftboard.staff.role", "MODERATOR").strip().toUpperCase(Locale.ROOT));
        StaffGrant result = directory.grant(grant, role);
        // Shown once, on the operator's terminal. It is never stored in the clear.
        log.warn("""

                {} is now {}. Add this to an authenticator app now; it will not be shown again.
                  Secret (manual entry): {}
                  Link (for a QR code):  {}
                Sign in at /admin/ with the account's email, password and the app's 6-digit code.
                """, result.username(), result.role(), result.secretBase32(), result.otpauthUri());
    }
}
