package com.liftboard.common.text;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Cleans text that users type before it is stored.
 *
 * <p>The app always renders user text as plain text, never as HTML, so the job here is to remove
 * characters that have no business in a name or bio: control characters, invisible formatting
 * characters that can disguise text (such as right-to-left overrides), and surrounding whitespace.
 */
public final class Text {

    /**
     * Control characters except tab and newline, plus Unicode format characters (category Cf)
     * except the zero-width joiner, which emoji sequences such as family emoji need.
     */
    private static final Pattern UNSAFE = Pattern.compile("[\\p{Cc}&&[^\\n\\t]]|[\\p{Cf}&&[^\\u200D]]");
    private static final Pattern UNSAFE_SINGLE_LINE = Pattern.compile("\\p{Cc}|[\\p{Cf}&&[^\\u200D]]");

    private Text() {
    }

    /**
     * Cleans one line of text, such as a display name.
     *
     * @param value the raw input, may be {@code null}
     * @return the cleaned text, or {@code null} if nothing is left
     */
    public static String singleLine(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = UNSAFE_SINGLE_LINE.matcher(Normalizer.normalize(value, Normalizer.Form.NFC)).replaceAll("").strip();
        return cleaned.isEmpty() ? null : cleaned;
    }

    /**
     * Cleans text that may span lines, such as a bio. Keeps newlines and tabs.
     *
     * @param value the raw input, may be {@code null}
     * @return the cleaned text, or {@code null} if nothing is left
     */
    public static String multiLine(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = UNSAFE.matcher(Normalizer.normalize(value, Normalizer.Form.NFC).replace("\r\n", "\n"))
                .replaceAll("").strip();
        return cleaned.isEmpty() ? null : cleaned;
    }

    /**
     * Normalizes an email address for lookups: trimmed and lowercased.
     *
     * @param email the raw address, may be {@code null}
     * @return the normalized address, or {@code null}
     */
    public static String normalizeEmail(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }
}
