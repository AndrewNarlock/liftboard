package com.liftboard.gyms.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Decides which OpenStreetMap elements become gyms on the map, and turns their tags into a name
 * and an address.
 *
 * <p>The download asks for fitness centres, gyms and sports centres with a lifting sport. Many of
 * those are places where nobody lifts (yoga and pilates studios, gymnastics, trampoline parks), so
 * they are dropped here unless their tags name a lifting sport. Private gyms (apartment buildings,
 * offices) are dropped too. Users can report anything these rules get wrong.
 */
public final class OsmGymRules {

    /** Sport tag values that clearly mean people lift there. */
    static final Set<String> LIFTING_SPORTS =
            Set.of("weightlifting", "powerlifting", "crossfit", "bodybuilding", "strongman");

    /**
     * Sport tag values too general to decide either way: many yoga and pilates studios are tagged
     * {@code fitness} too, so these neither keep nor drop a place.
     */
    static final Set<String> GENERAL_SPORTS = Set.of("fitness", "multi");

    /** Sport tag values for places where people do not lift. */
    static final Set<String> NON_LIFTING_SPORTS = Set.of("yoga", "pilates", "gymnastics", "dance", "trampoline",
            "climbing", "swimming", "martial_arts", "karate", "judo", "taekwondo", "aikido", "boxing",
            "kickboxing", "cycling", "barre", "tennis", "squash", "golf");

    /** Names that give away a place where people do not lift. Whole words only. */
    private static final Pattern NON_LIFTING_NAME = Pattern.compile(
            "\\b(yoga|pilates|barre|gymnastics?|dance|ballet|trampoline|jump|bounce|karate|tae ?kwon ?do|judo|"
                    + "jiu[- ]?jitsu|martial arts|swim|climbing|bouldering|spin|cycle(bar)?|cycling|cheer|"
                    + "stretch|little gym)\\b",
            Pattern.CASE_INSENSITIVE);

    /** Access values that keep the public out. */
    private static final Set<String> PRIVATE_ACCESS = Set.of("private", "no");

    private OsmGymRules() {
    }

    /**
     * Turns an element into a gym, or rejects it.
     *
     * @param element the downloaded element
     * @return the gym, or empty if the element has no position or name, is private, or is not a
     *     place where people lift
     */
    public static Optional<OsmGym> toGym(OsmElement element) {
        if (element.position() == null) {
            return Optional.empty();
        }
        Optional<String> name = element.tag("name").or(() -> element.tag("brand"));
        if (name.isEmpty()) {
            return Optional.empty();
        }
        if (element.tag("access").map(a -> PRIVATE_ACCESS.contains(a.toLowerCase(Locale.ROOT))).orElse(false)) {
            return Optional.empty();
        }
        Set<String> sports = sports(element);
        if (sports.stream().noneMatch(LIFTING_SPORTS::contains)) {
            Set<String> specific = sports.stream().filter(s -> !GENERAL_SPORTS.contains(s))
                    .collect(Collectors.toUnmodifiableSet());
            boolean onlyOtherSports = !specific.isEmpty() && NON_LIFTING_SPORTS.containsAll(specific);
            if (onlyOtherSports || NON_LIFTING_NAME.matcher(name.get()).find()) {
                return Optional.empty();
            }
        }
        return Optional.of(new OsmGym(element.type(), element.id(), truncate(name.get(), Gym.MAX_NAME_LENGTH),
                address(element).orElse(null), element.position()));
    }

    /**
     * Builds a one-line address from OSM address tags, for example
     * {@code 3810 Bridgeport Way W, University Place, WA 98466}.
     *
     * @param element the element
     * @return the address, or empty if the element has no address tags
     */
    static Optional<String> address(OsmElement element) {
        Optional<String> full = element.tag("addr:full");
        if (full.isPresent()) {
            return Optional.of(truncate(full.get(), Gym.MAX_ADDRESS_LENGTH));
        }
        Optional<String> street = firstValue(element, "addr:street");
        Optional<String> city = firstValue(element, "addr:city");
        if (street.isEmpty() && city.isEmpty()) {
            // A state or postcode alone does not help anyone find the gym.
            return Optional.empty();
        }
        List<String> parts = new ArrayList<>();
        // A house number means nothing without its street.
        street.ifPresent(s -> parts.add(joinPresent(firstValue(element, "addr:housenumber"), street)));
        city.ifPresent(parts::add);
        String region = joinPresent(firstValue(element, "addr:state"), firstValue(element, "addr:postcode"));
        if (!region.isEmpty()) {
            parts.add(region);
        }
        if (parts.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(truncate(String.join(", ", parts), Gym.MAX_ADDRESS_LENGTH));
    }

    private static Set<String> sports(OsmElement element) {
        return element.tag("sport")
                .map(value -> Arrays.stream(value.split(";"))
                        .map(s -> s.strip().toLowerCase(Locale.ROOT))
                        .filter(s -> !s.isEmpty())
                        .collect(Collectors.toUnmodifiableSet()))
                .orElse(Set.of());
    }

    /**
     * Returns the first of a tag's values. OSM separates several values with semicolons, for
     * example {@code 27072;27073} for a building with two house numbers.
     */
    private static Optional<String> firstValue(OsmElement element, String key) {
        return element.tag(key).map(v -> v.split(";", -1)[0].strip()).filter(v -> !v.isEmpty());
    }

    /** Joins the values that are present with a space, for example a house number and a street. */
    private static String joinPresent(Optional<String> first, Optional<String> second) {
        return String.join(" ", Stream.concat(first.stream(), second.stream()).toList());
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max).strip();
    }
}
