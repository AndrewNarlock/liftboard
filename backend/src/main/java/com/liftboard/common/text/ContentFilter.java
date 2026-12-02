package com.liftboard.common.text;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The basic text filter for slurs and spam (docs/PLAN.md section 5.6, docs/adr/0015).
 *
 * <p>It blocks hateful slurs and obvious spam, and nothing else: ordinary swearing is allowed. The
 * list of blocked terms is a resource file ({@code moderation/blocked-terms.txt}), one term per line.
 * A term is matched as a whole word after the text is lowercased, stripped of accents, and common
 * letter swaps are undone ({@code 0} for {@code o}, {@code @} for {@code a} and so on). Each letter
 * may repeat ({@code baaad} matches {@code bad}), a trailing {@code s} is allowed, and words spelled
 * out with single letters ({@code b a d}) are joined first. Matching whole words avoids blocking
 * innocent words that happen to contain a term.
 *
 * <p>Terms marked with {@code !} are unambiguous enough to also be searched for inside usernames,
 * where there are no spaces to separate words.
 *
 * <p>This is a deliberately simple first line. Reports and moderators handle what it misses.
 */
public final class ContentFilter {

    /** Where the blocked terms live on the classpath. */
    public static final String TERMS_RESOURCE = "/moderation/blocked-terms.txt";

    /** Why a text was refused. */
    public enum Problem {
        /** It contains a blocked term. */
        BLOCKED_WORDS("contains language that isn't allowed"),
        /** It has too many links or a long run of one repeated character. */
        SPAM("looks like spam");

        private final String message;

        Problem(String message) {
            this.message = message;
        }

        /**
         * Returns the message shown next to the field.
         *
         * @return for example {@code contains language that isn't allowed}
         */
        public String message() {
            return message;
        }
    }

    /** One code point repeated this many times in a row counts as spam. */
    static final int MAX_REPEATED_RUN = 25;

    private static final Pattern LINK = Pattern.compile(
            "(?i)\\b(?:https?://|www\\.)\\S+|\\b[a-z0-9-]{2,}\\.(?:com|net|org|io|ru|xyz|ly|co|info|biz|me|app"
                    + "|link|click|top|shop|site|online|live|store|gg|tk)\\b(?:/\\S*)?");
    private static final Pattern NON_LETTERS = Pattern.compile("[^\\p{L}]+");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern DIGITS_AND_UNDERSCORES = Pattern.compile("[0-9_]+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern TRAILING_PUNCTUATION = Pattern.compile("[^\\p{L}\\p{N}]+$");

    private static volatile ContentFilter standard;

    private final Pattern wordPattern;
    private final Pattern usernamePattern;

    /**
     * Creates a filter from lists of terms.
     *
     * @param words terms matched as whole words, in lowercase letters
     * @param strongWords terms also searched for inside usernames; they are matched as words too
     */
    public ContentFilter(List<String> words, List<String> strongWords) {
        List<String> all = new ArrayList<>(words);
        all.addAll(strongWords);
        this.wordPattern = all.isEmpty() ? null
                : Pattern.compile("^(?:" + String.join("|", all.stream().map(ContentFilter::stretchy).toList()) + ")s*$");
        this.usernamePattern = strongWords.isEmpty() ? null
                : Pattern.compile(String.join("|", strongWords.stream().map(ContentFilter::stretchy).toList()));
    }

    /**
     * Returns the filter built from the bundled term list. It is loaded once and shared.
     *
     * @return the standard filter
     * @throws UncheckedIOException if the bundled list cannot be read
     */
    public static ContentFilter standard() {
        ContentFilter filter = standard;
        if (filter == null) {
            synchronized (ContentFilter.class) {
                filter = standard;
                if (filter == null) {
                    filter = load(ContentFilter.class.getResourceAsStream(TERMS_RESOURCE));
                    standard = filter;
                }
            }
        }
        return filter;
    }

    /**
     * Reads a term list: one term per line, {@code #} starts a comment, {@code !} in front marks a
     * term that is also searched for inside usernames.
     *
     * @param in the list, UTF-8; closed when done
     * @return the filter
     * @throws UncheckedIOException if it cannot be read, or {@code in} is {@code null}
     */
    public static ContentFilter load(InputStream in) {
        if (in == null) {
            throw new UncheckedIOException(new IOException("blocked terms list not found: " + TERMS_RESOURCE));
        }
        List<String> words = new ArrayList<>();
        List<String> strong = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String term = line.strip();
                if (term.isEmpty() || term.startsWith("#")) {
                    continue;
                }
                boolean isStrong = term.startsWith("!");
                String letters = normalizeLetters(isStrong ? term.substring(1) : term);
                if (letters.isEmpty()) {
                    continue;
                }
                (isStrong ? strong : words).add(letters);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new ContentFilter(words, strong);
    }

    /**
     * Checks free text such as a post, a comment, a bio or a display name.
     *
     * @param text the cleaned text, or {@code null}
     * @param maxLinks how many links are allowed before it counts as spam
     * @return the problem, or empty if the text is acceptable
     */
    public Optional<Problem> check(String text, int maxLinks) {
        if (text == null || text.isEmpty()) {
            return Optional.empty();
        }
        if (containsBlockedWord(text)) {
            return Optional.of(Problem.BLOCKED_WORDS);
        }
        if (countLinks(text) > maxLinks || hasLongRun(text)) {
            return Optional.of(Problem.SPAM);
        }
        return Optional.empty();
    }

    /**
     * Checks a username. Strong terms are searched for anywhere in it, other terms as the parts
     * between underscores and digits.
     *
     * @param username a username that already has the right format
     * @return {@code true} if it must be refused
     */
    public boolean blocksUsername(String username) {
        if (username == null || username.isEmpty()) {
            return false;
        }
        // Digits may stand for letters ("f4g") or separate words ("bad123"), so try both readings.
        if (containsBlockedWord(username.replace('_', ' '))
                || containsBlockedWord(DIGITS_AND_UNDERSCORES.matcher(username).replaceAll(" "))) {
            return true;
        }
        if (usernamePattern == null) {
            return false;
        }
        String squashed = normalizeLetters(undoSwaps(username.toLowerCase(Locale.ROOT)));
        return usernamePattern.matcher(squashed).find();
    }

    private boolean containsBlockedWord(String text) {
        if (wordPattern == null) {
            return false;
        }
        List<String> tokens = tokens(text);
        Matcher matcher = wordPattern.matcher("");
        StringBuilder spelled = new StringBuilder();
        for (String token : tokens) {
            if (matcher.reset(token).matches()) {
                return true;
            }
            // Words spelled out one letter at a time ("b a d") are joined and checked as one word.
            if (token.length() == 1) {
                spelled.append(token);
                continue;
            }
            if (spelled.length() > 1 && matcher.reset(spelled).matches()) {
                return true;
            }
            spelled.setLength(0);
        }
        return spelled.length() > 1 && matcher.reset(spelled).matches();
    }

    /** Splits text into lowercase words of letters only, with letter swaps undone. */
    static List<String> tokens(String text) {
        List<String> tokens = new ArrayList<>();
        for (String chunk : WHITESPACE.split(stripMarks(text).toLowerCase(Locale.ROOT))) {
            // Punctuation after a word ("bad!") is punctuation, not a disguised letter.
            String word = undoSwaps(TRAILING_PUNCTUATION.matcher(chunk).replaceAll(""));
            for (String part : NON_LETTERS.split(word)) {
                if (!part.isEmpty()) {
                    tokens.add(part);
                }
            }
        }
        return tokens;
    }

    /** Counts links in a text. */
    static int countLinks(String text) {
        Matcher matcher = LINK.matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    /** Whether one code point (other than whitespace) repeats {@link #MAX_REPEATED_RUN} times in a row. */
    static boolean hasLongRun(String text) {
        int run = 0;
        int previous = -1;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp)) {
                run = 0;
                previous = -1;
                continue;
            }
            run = cp == previous ? run + 1 : 1;
            previous = cp;
            if (run >= MAX_REPEATED_RUN) {
                return true;
            }
        }
        return false;
    }

    private static String stripMarks(String text) {
        return MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFKD)).replaceAll("");
    }

    /** Undoes common look-alike swaps: digits and symbols used in place of letters. */
    private static String undoSwaps(String lower) {
        StringBuilder out = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            out.append(switch (c) {
                case '0' -> 'o';
                case '1', '!', '|' -> 'i';
                case '3' -> 'e';
                case '4', '@' -> 'a';
                case '5', '$' -> 's';
                case '7', '+' -> 't';
                default -> c;
            });
        }
        return out.toString();
    }

    private static String normalizeLetters(String term) {
        return NON_LETTERS.matcher(stripMarks(term).toLowerCase(Locale.ROOT)).replaceAll("");
    }

    /** A term as a pattern in which every letter may repeat: {@code bad} becomes {@code b+a+d+}. */
    private static String stretchy(String letters) {
        StringBuilder pattern = new StringBuilder();
        letters.codePoints().forEach(cp -> pattern.append(Pattern.quote(Character.toString(cp))).append('+'));
        return pattern.toString();
    }
}
