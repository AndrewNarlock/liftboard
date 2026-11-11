package com.liftboard.system.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.system.domain.SystemStatus;
import com.liftboard.system.repository.DatabaseProbe;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Service;

/** Answers "is the service usable right now?" for clients such as the mobile app. */
@Service
public class SystemStatusService {

    /** Reported when the application runs without build metadata, for example from an IDE. */
    static final String UNKNOWN_VERSION = "dev";

    private final DatabaseProbe databaseProbe;
    private final Clock clock;
    private final String version;

    /**
     * Creates the service.
     *
     * @param databaseProbe checks the database connection
     * @param clock the application clock
     * @param buildProperties build metadata, present only in a packaged build
     */
    public SystemStatusService(DatabaseProbe databaseProbe, Clock clock, ObjectProvider<BuildProperties> buildProperties) {
        this.databaseProbe = databaseProbe;
        this.clock = clock;
        BuildProperties build = buildProperties.getIfAvailable();
        this.version = build == null || build.getVersion() == null ? UNKNOWN_VERSION : build.getVersion();
    }

    /**
     * Checks that the service can do real work, which today means it can reach its database.
     *
     * @return the current status when everything works
     * @throws ApiException with {@link ErrorCode#SERVICE_UNAVAILABLE} when the database cannot be reached
     */
    public SystemStatus check() {
        if (!databaseProbe.isReachable()) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "The service is temporarily unavailable.");
        }
        // Milliseconds are as precise as any client needs, and every JSON date parser handles them.
        return new SystemStatus(version, clock.instant().truncatedTo(ChronoUnit.MILLIS));
    }
}
