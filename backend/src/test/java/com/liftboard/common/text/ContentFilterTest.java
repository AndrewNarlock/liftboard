package com.liftboard.common.text;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.common.text.ContentFilter.Problem;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The slur and spam filter. Most cases use stand-in terms ("bad", "vile") so the rules are readable;
 * the bundled list is checked by reading its own terms, so no slur is written out in this file.
 */
class ContentFilterTest {

    private final ContentFilter filter = new ContentFilter(List.of("bad", "rude"), List.of("vile"));

    @Nested
    class Words {

        @ParameterizedTest
        @ValueSource(strings = {
            "bad", "BAD", "so bad", "bad!", "you are bad.", "baaaad", "bads", "b4d", "b@d", "bäd", "b a d",
            "this is b a d ok", "r u d e", "vile", "v1le", "rude\nperson", "b-a-d"
        })
        void blocksTheTermsAndCommonDisguises(String text) {
            assertThat(filter.check(text, 2)).contains(Problem.BLOCKED_WORDS);
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "badge", "abad", "badminton", "crude", "rudeness", "servile", "villa", "great lift",
            "b ad", "a b", "hello world", ""
        })
        void allowsWordsThatOnlyContainATerm(String text) {
            assertThat(filter.check(text, 2)).isEmpty();
        }

        @Test
        void allowsNothingWhenGivenNull() {
            assertThat(filter.check(null, 0)).isEmpty();
        }

        @Test
        void anEmptyListBlocksNothing() {
            ContentFilter none = new ContentFilter(List.of(), List.of());
            assertThat(none.check("anything at all", 2)).isEmpty();
            assertThat(none.blocksUsername("anything")).isFalse();
        }
    }

    @Nested
    class Usernames {

        @ParameterizedTest
        @ValueSource(strings = {"bad", "the_bad_guy", "bad123", "x_b4d", "vile", "supervile99", "xxvilexx", "V1LE"})
        void blocksTermsInUsernames(String username) {
            assertThat(filter.blocksUsername(username)).isTrue();
        }

        @ParameterizedTest
        @ValueSource(strings = {"badger", "crude_oil", "lifter_42", "rudeboy", "squat_king"})
        void allowsOrdinaryUsernames(String username) {
            // Only strong terms are searched for inside a username; others must stand alone.
            assertThat(filter.blocksUsername(username)).isFalse();
        }

        @Test
        void allowsNothingWhenEmpty() {
            assertThat(filter.blocksUsername("")).isFalse();
            assertThat(filter.blocksUsername(null)).isFalse();
        }
    }

    @Nested
    class Spam {

        @Test
        void countsLinks() {
            assertThat(ContentFilter.countLinks("see https://a.example/x and www.b.example and c-shop.com/deal")).isEqualTo(3);
            assertThat(ContentFilter.countLinks("no links, just 100.5 kg at 3.30pm")).isZero();
        }

        @Test
        void refusesMoreLinksThanAllowed() {
            assertThat(filter.check("https://a.example https://b.example", 2)).isEmpty();
            assertThat(filter.check("https://a.example https://b.example https://c.example", 2)).contains(Problem.SPAM);
            assertThat(filter.check("visit cheap-pills.com", 0)).contains(Problem.SPAM);
        }

        @Test
        void refusesALongRunOfOneCharacter() {
            String run = "a".repeat(ContentFilter.MAX_REPEATED_RUN);
            assertThat(filter.check("so " + run, 2)).contains(Problem.SPAM);
            assertThat(filter.check("so " + "a".repeat(ContentFilter.MAX_REPEATED_RUN - 1), 2)).isEmpty();
            assertThat(filter.check("🔥".repeat(ContentFilter.MAX_REPEATED_RUN), 2)).contains(Problem.SPAM);
            // Spaces break a run, so long gaps or line breaks are fine.
            assertThat(filter.check("a" + " ".repeat(40) + "b", 2)).isEmpty();
        }

        @Test
        void blockedWordsAreReportedBeforeSpam() {
            assertThat(filter.check("bad https://a.example https://b.example https://c.example", 0))
                    .contains(Problem.BLOCKED_WORDS);
        }

        @Test
        void eachProblemHasAMessage() {
            for (Problem problem : Problem.values()) {
                assertThat(problem.message()).isNotBlank();
            }
        }
    }

    @Nested
    class BundledList {

        @Test
        void loadsAndBlocksEveryTermItLists() throws Exception {
            ContentFilter standard = ContentFilter.standard();
            assertThat(ContentFilter.standard()).isSameAs(standard);
            List<String> lines;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    ContentFilter.class.getResourceAsStream(ContentFilter.TERMS_RESOURCE), StandardCharsets.UTF_8))) {
                lines = reader.lines().map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList();
            }
            assertThat(lines).hasSizeGreaterThan(10);
            for (String line : lines) {
                boolean strong = line.startsWith("!");
                String term = strong ? line.substring(1) : line;
                assertThat(term).matches("[a-z]+");
                assertThat(standard.check("you " + term, 2)).as(term).contains(Problem.BLOCKED_WORDS);
                assertThat(standard.check(term.toUpperCase() + "S", 2)).as(term).contains(Problem.BLOCKED_WORDS);
                assertThat(standard.check(String.join(" ", term.split("")), 2)).as(term)
                        .contains(Problem.BLOCKED_WORDS);
                assertThat(standard.blocksUsername("x_" + term + "_9")).as(term).isTrue();
                if (strong) {
                    assertThat(standard.blocksUsername("xx" + term + "xx")).as(term).isTrue();
                }
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "Hit a new squat PR today, felt great", "Spicy chicken after leg day", "The Niger river",
            "Spotted a raccoon by the gym", "Fire retardant coating", "Visiting Pakistan next month",
            "Cocoon mode: sleep", "Sniggered at my own form check", "Damn, that was a heavy set",
            "shit, this hurts", "fagioli for dinner", "Scunthorpe United fan"
        })
        void allowsOrdinaryGymTalkIncludingSwearing(String text) {
            assertThat(ContentFilter.standard().check(text, 2)).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"squat_king", "raccoon_lifts", "spicy_bench", "deadlift_dad", "niger_delta_gym"})
        void allowsOrdinaryUsernames(String username) {
            assertThat(ContentFilter.standard().blocksUsername(username)).isFalse();
        }
    }

    @Test
    void aMissingListFailsLoudly() {
        assertThatThrownBy(() -> ContentFilter.load(null)).isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void loadSkipsCommentsAndBlankLines() {
        ContentFilter loaded = ContentFilter.load(new ByteArrayInputStream(
                "# comment\n\n  bad  \n!vile\n!\n".getBytes(StandardCharsets.UTF_8)));
        assertThat(loaded.check("bad", 2)).isEqualTo(Optional.of(Problem.BLOCKED_WORDS));
        assertThat(loaded.blocksUsername("supervile")).isTrue();
        assertThat(loaded.blocksUsername("superbad")).isFalse();
    }
}
