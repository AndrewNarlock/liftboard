package com.liftboard.training.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Workout tracker settings, read from {@code liftboard.training.*} (docs/PLAN.md section 19).
 *
 * @param freeRoutines how many routines a free account can have
 * @param premiumRoutines how many routines a Premium account can have
 */
@ConfigurationProperties("liftboard.training")
@Validated
public record TrainingProperties(
        @Min(1) @Max(1000) @DefaultValue("4") int freeRoutines,
        @Min(1) @Max(1000) @DefaultValue("50") int premiumRoutines) {
}
