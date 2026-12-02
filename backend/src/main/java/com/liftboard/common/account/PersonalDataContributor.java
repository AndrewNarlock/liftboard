package com.liftboard.common.account;

import java.util.UUID;

/**
 * Implemented by any feature that stores personal data, so the data export (docs/PLAN.md section 7)
 * includes it. Each implementation adds one named section to the export.
 */
public interface PersonalDataContributor {

    /**
     * Returns the section's name in the export document.
     *
     * @return a short camelCase name, for example {@code signIn}
     */
    String sectionName();

    /**
     * Collects everything this feature stores about the user.
     *
     * @param userId whose data
     * @return a value that serializes to JSON (records, lists, maps)
     */
    Object exportFor(UUID userId);
}
