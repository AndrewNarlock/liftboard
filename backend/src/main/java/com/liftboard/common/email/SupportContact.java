package com.liftboard.common.email;

import java.util.Locale;

/**
 * Where people write for help or to appeal a ban. Emails come from a no-reply sender, so messages
 * that invite a reply name this address instead.
 *
 * @param email the support address, from {@code liftboard.email.support}
 */
public record SupportContact(String email) {

    /** The development default. Production refuses to start with it. */
    public static final String PLACEHOLDER = "support@liftboard.invalid";

    /**
     * The sentence that tells a suspended person how to appeal.
     *
     * @return for example "To appeal, email support@example.com."
     */
    public String appeal() {
        return "To appeal, email " + email + ".";
    }

    /**
     * Whether this is the development placeholder rather than a real address.
     *
     * @return {@code true} for an address in the reserved {@code .invalid} domain
     */
    public boolean isPlaceholder() {
        return email.toLowerCase(Locale.ROOT).endsWith(".invalid");
    }
}
