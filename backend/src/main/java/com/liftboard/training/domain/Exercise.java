package com.liftboard.training.domain;

import java.util.UUID;

/**
 * An exercise the user can put in a routine.
 *
 * @param id the exercise
 * @param name its name
 * @param builtIn whether it is on the starter list everyone shares; the user's own can be deleted
 */
public record Exercise(UUID id, String name, boolean builtIn) {
}
