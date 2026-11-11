package com.liftboard.system.repository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Checks whether the database answers a trivial query. */
@Repository
public class DatabaseProbe {

    private static final Logger log = LoggerFactory.getLogger(DatabaseProbe.class);

    private final JdbcTemplate jdbc;

    /**
     * Creates the probe.
     *
     * @param jdbc the application's JDBC access
     */
    public DatabaseProbe(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Runs {@code SELECT 1}.
     *
     * @return {@code true} if the database answered; {@code false} if it could not be reached or
     *     the query failed. The failure is logged here and never thrown.
     */
    public boolean isReachable() {
        try {
            Integer one = jdbc.queryForObject("SELECT 1", Integer.class);
            return one != null && one == 1;
        } catch (DataAccessException ex) {
            log.warn("Database probe failed: {}", ex.getMessage());
            return false;
        }
    }
}
