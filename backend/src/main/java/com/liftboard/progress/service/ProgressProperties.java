package com.liftboard.progress.service;

import com.liftboard.progress.domain.XpAmounts;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.LocalDate;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Levels, XP and achievements settings, read from {@code liftboard.progress.*} (docs/adr/0021).
 *
 * @param premiumAchievements whether Premium achievements and verified-lift XP are on; off until lift
 *     videos exist (Phase 7)
 * @param launchDate the public launch date, for Founding Lifter; empty until it is known, and then
 *     nobody earns it
 * @param foundingWindow how long after launch a sign-up counts for Founding Lifter
 * @param kingOfTheHill how long a first place must be held for King of the Hill
 * @param backfillBatch how many accounts one run of the backfill job re-checks
 * @param xp the XP amounts and daily limits
 */
@ConfigurationProperties("liftboard.progress")
@Validated
public record ProgressProperties(
        @DefaultValue("false") boolean premiumAchievements,
        LocalDate launchDate,
        @NotNull @DefaultValue("90d") Duration foundingWindow,
        @NotNull @DefaultValue("30d") Duration kingOfTheHill,
        @Min(1) @Max(10_000) @DefaultValue("200") int backfillBatch,
        @Valid @NotNull @DefaultValue Xp xp) {

    /**
     * XP amounts and daily limits (docs/PLAN.md section 18.3).
     *
     * @param lift XP for logging a lift
     * @param paidLiftsPerDay lifts a local day that earn lift XP
     * @param firstOfDay XP for the first lift of a local day
     * @param personalBest XP for a personal best, once per lift type a day
     * @param passed XP for passing someone on a gym board
     * @param paidPassesPerDay passes a local day that earn XP
     * @param tookFirst XP for taking first place on a gym's board
     * @param tookFirstCooldown how long before first place on the same board pays again
     * @param verified XP for a lift whose video was approved
     */
    public record Xp(
            @Min(0) @Max(10_000) @DefaultValue("20") int lift,
            @Min(0) @Max(20) @DefaultValue("5") int paidLiftsPerDay,
            @Min(0) @Max(10_000) @DefaultValue("25") int firstOfDay,
            @Min(0) @Max(10_000) @DefaultValue("50") int personalBest,
            @Min(0) @Max(10_000) @DefaultValue("25") int passed,
            @Min(0) @Max(100) @DefaultValue("3") int paidPassesPerDay,
            @Min(0) @Max(10_000) @DefaultValue("100") int tookFirst,
            @NotNull @DefaultValue("30d") Duration tookFirstCooldown,
            @Min(0) @Max(10_000) @DefaultValue("100") int verified) {

        /** @return the amounts as the domain takes them */
        public XpAmounts amounts() {
            return new XpAmounts(lift, paidLiftsPerDay, firstOfDay, personalBest, passed, paidPassesPerDay, tookFirst,
                    tookFirstCooldown, verified);
        }
    }
}
