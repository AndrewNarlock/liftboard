package com.liftboard.users.api;

import com.liftboard.users.domain.Division;
import com.liftboard.users.domain.ProfileVisibility;
import com.liftboard.users.domain.UnitPreference;
import com.liftboard.users.service.ProfileViews.ProfileChanges;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Changes to the caller's profile. Leave a field out to keep it. Send an empty string to clear the
 * display name or bio.
 *
 * <p>The size limits here only stop absurd payloads early. The real limits (50 and 300 characters
 * after cleaning) are checked by the profile service.
 *
 * @param displayName up to 50 characters
 * @param bio up to 300 characters
 * @param birthDate the birth date; the user must stay 18 or older
 * @param division the leaderboard division
 * @param heightCm 100 to 250
 * @param unitPreference how the app shows weights
 * @param profileVisibility who can see the profile
 * @param hideBodyStats hide age group and weight class from others
 * @param showOnLeaderboards appear on gym leaderboards
 */
@Schema(name = "UpdateProfileRequest")
public record UpdateProfileRequest(
        @Size(max = 200) String displayName,
        @Size(max = 1000) String bio,
        LocalDate birthDate,
        Division division,
        @Min(100) @Max(250) Integer heightCm,
        UnitPreference unitPreference,
        ProfileVisibility profileVisibility,
        Boolean hideBodyStats,
        Boolean showOnLeaderboards) {

    ProfileChanges toChanges() {
        return new ProfileChanges(displayName, bio, birthDate, division, heightCm, unitPreference,
                profileVisibility, hideBodyStats, showOnLeaderboards);
    }
}
