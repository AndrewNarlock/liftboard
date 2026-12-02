package com.liftboard.users.service;

import com.liftboard.common.account.PersonalDataContributor;
import com.liftboard.users.repository.BodyWeightRepository;
import com.liftboard.users.service.ProfileViews.BodyWeight;
import com.liftboard.users.service.ProfileViews.MyProfile;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds the "download my data" document (docs/PLAN.md section 7): everything stored about the
 * caller, in one JSON document. Features that store personal data add a section by implementing
 * {@link PersonalDataContributor}.
 */
@Service
public class DataExportService {

    private final ProfileService profiles;
    private final BodyWeightRepository bodyWeights;
    private final List<PersonalDataContributor> contributors;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param profiles reads the profile
     * @param bodyWeights reads the weight history
     * @param contributors every feature's section
     * @param clock the application clock
     */
    public DataExportService(ProfileService profiles, BodyWeightRepository bodyWeights,
            List<PersonalDataContributor> contributors, Clock clock) {
        this.profiles = profiles;
        this.bodyWeights = bodyWeights;
        this.contributors = List.copyOf(contributors);
        this.clock = clock;
    }

    /**
     * Collects the caller's data.
     *
     * @param userId the caller
     * @return the export
     */
    @Transactional(readOnly = true)
    public DataExport export(UUID userId) {
        MyProfile profile = profiles.me(userId);
        List<BodyWeight> weights = bodyWeights.findAllByUserIdOrderByRecordedAtDesc(userId).stream()
                .map(e -> new BodyWeight(e.weightKg(), e.recordedAt()))
                .toList();
        Map<String, Object> sections = new LinkedHashMap<>();
        for (PersonalDataContributor contributor : contributors) {
            sections.put(contributor.sectionName(), contributor.exportFor(userId));
        }
        return new DataExport(clock.instant(), profile, weights, sections);
    }

    /**
     * The export document.
     *
     * @param generatedAt when it was made
     * @param profile the profile, including private fields
     * @param bodyWeight every body-weight measurement, newest first
     * @param other one section per feature that stores personal data
     */
    public record DataExport(Instant generatedAt, MyProfile profile, List<BodyWeight> bodyWeight,
            Map<String, Object> other) {
    }
}
