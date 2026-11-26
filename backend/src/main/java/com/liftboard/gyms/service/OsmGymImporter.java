package com.liftboard.gyms.service;

import com.liftboard.common.id.Ids;
import com.liftboard.gyms.domain.OsmElement;
import com.liftboard.gyms.domain.OsmGym;
import com.liftboard.gyms.domain.OsmGymRules;
import com.liftboard.gyms.repository.GymQueries;
import com.liftboard.gyms.repository.GymQueries.UpsertOutcome;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves downloaded OpenStreetMap elements as gyms. Safe to run again and again: each gym is keyed
 * by its OSM type and id, so a re-run updates changed gyms and adds new ones, never duplicates.
 *
 * <p>A downloaded element that the rules reject is hidden if an earlier import had added it (the
 * rules may have improved since). Gyms that are simply missing from a download are left alone: a
 * partial download must never close real gyms. Users report closed gyms instead.
 */
@Service
public class OsmGymImporter {

    private final GymQueries queries;
    private final GymAreaCache areaCache;
    private final Clock clock;

    /**
     * Creates the importer.
     *
     * @param queries the upsert
     * @param areaCache cleared after an import that changed something
     * @param clock the application clock
     */
    public OsmGymImporter(GymQueries queries, GymAreaCache areaCache, Clock clock) {
        this.queries = queries;
        this.areaCache = areaCache;
        this.clock = clock;
    }

    /**
     * Imports elements in one transaction: all of them are saved, or none.
     *
     * @param elements the downloaded elements
     * @return what happened
     */
    @Transactional
    public ImportResult importElements(List<OsmElement> elements) {
        Instant now = clock.instant();
        int inserted = 0;
        int updated = 0;
        int unchanged = 0;
        int skipped = 0;
        int hidden = 0;
        for (OsmElement element : elements) {
            Optional<OsmGym> gym = OsmGymRules.toGym(element);
            if (gym.isEmpty()) {
                skipped++;
                if (queries.hideOsm(element.type(), element.id(), now)) {
                    hidden++;
                }
                continue;
            }
            UpsertOutcome outcome = queries.upsertOsm(gym.get(), Ids.newId(clock), now);
            switch (outcome) {
                case INSERTED -> inserted++;
                case UPDATED -> updated++;
                case UNCHANGED -> unchanged++;
            }
        }
        if (inserted + updated + hidden > 0) {
            areaCache.clear();
        }
        return new ImportResult(elements.size(), skipped, hidden, inserted, updated, unchanged);
    }

    /**
     * The outcome of an import.
     *
     * @param downloaded how many elements were downloaded
     * @param skipped how many were not gyms (see {@link OsmGymRules})
     * @param hidden how many of those had been imported before and are now hidden
     * @param inserted how many new gyms were added
     * @param updated how many existing gyms changed
     * @param unchanged how many were already up to date
     */
    public record ImportResult(int downloaded, int skipped, int hidden, int inserted, int updated, int unchanged) {
    }
}
