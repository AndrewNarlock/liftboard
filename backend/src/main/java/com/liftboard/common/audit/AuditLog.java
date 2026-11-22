package com.liftboard.common.audit;

import com.liftboard.common.crypto.Hashing;
import com.liftboard.common.crypto.SecretKeys;
import com.liftboard.common.id.Ids;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes security-relevant events to the append-only {@code audit_log} table.
 *
 * <p>Entries join the caller's transaction, so an event is recorded exactly when the change it
 * describes is committed. IP addresses are stored only as an HMAC. Details must never hold
 * secrets, emails or body data.
 */
@Component
public class AuditLog {

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final SecretKeys keys;
    private final Clock clock;

    /**
     * Creates the writer.
     *
     * @param jdbc database access
     * @param json serializes the details
     * @param keys provides the key for IP hashing
     * @param clock the application clock
     */
    public AuditLog(JdbcTemplate jdbc, JsonMapper json, SecretKeys keys, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.keys = keys;
        this.clock = clock;
    }

    /**
     * Records an event.
     *
     * @param event what happened
     * @param actorId who did it, or {@code null} for an anonymous caller
     * @param targetId the user or object affected, or {@code null}
     * @param ipAddress the caller's IP address, or {@code null}; stored only as an HMAC
     * @param details extra non-sensitive facts, or an empty map
     */
    public void record(AuditEvent event, UUID actorId, String targetId, String ipAddress, Map<String, ?> details) {
        String ipHash = ipAddress == null ? null : Hashing.hmacSha256Hex(keys.hmacKey(), "ip:" + ipAddress);
        String detailsJson = details == null || details.isEmpty() ? null : json.writeValueAsString(details);
        jdbc.update("""
                INSERT INTO audit_log (id, actor_id, action, target_type, target_id, ip_hash, details, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?)
                """,
                Ids.newId(clock), actorId, event.name(), event.targetType(), targetId, ipHash, detailsJson,
                Timestamp.from(clock.instant()));
    }
}
