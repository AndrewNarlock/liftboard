package com.liftboard.gyms.repository;

import com.liftboard.gyms.domain.Gym;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads single gyms by id. Spatial and text queries live in {@link GymQueries}. */
public interface GymRepository extends JpaRepository<Gym, UUID> {
}
