package com.liftboard.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * Base class for entities whose id the application assigns (UUIDv7, see {@code Ids}).
 *
 * <p>Spring Data treats an entity with a non-null id as existing and would run a SELECT before
 * every insert. Tracking "new" here lets {@code save()} insert directly.
 */
@MappedSuperclass
public abstract class BaseEntity implements Persistable<UUID> {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Transient
    private boolean isNew = true;

    /** For JPA only. */
    protected BaseEntity() {
    }

    /**
     * Creates a new, not yet saved entity.
     *
     * @param id the primary key
     */
    protected BaseEntity(UUID id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    @Override
    public UUID getId() {
        return id;
    }

    /**
     * Returns the primary key.
     *
     * @return the id
     */
    public UUID id() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        isNew = false;
    }

    /** Two entities are equal when they are of the same class and have the same id. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other != null && getClass() == other.getClass() && Objects.equals(id, ((BaseEntity) other).id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
