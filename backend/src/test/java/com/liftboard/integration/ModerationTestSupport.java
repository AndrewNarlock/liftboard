package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.auth.domain.StaffRole;
import com.liftboard.auth.domain.Totp;
import com.liftboard.auth.service.StaffDirectory;
import com.liftboard.auth.service.StaffDirectory.StaffGrant;
import java.io.ByteArrayOutputStream;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** Helpers for the Phase 5 tests: staff accounts, admin calls and the audit log. */
abstract class ModerationTestSupport extends SocialTestSupport {

    @Autowired
    protected StaffDirectory staffDirectory;

    /**
     * A signed-in staff member.
     *
     * @param account their app account
     * @param secret their TOTP secret
     * @param token their staff token
     */
    protected record Staff(TestAccount account, byte[] secret, String token) {
    }

    /** Makes a new account staff and signs it in to the admin API with password and code. */
    protected Staff staff(StaffRole role) throws Exception {
        TestAccount account = signUp();
        StaffGrant grant = staffDirectory.grant(account.username(), role);
        byte[] secret = base32(grant.secretBase32());
        HttpResponse<String> response = staffSignIn(account.email(), PASSWORD, currentCode(secret));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode session = body(response);
        assertThat(session.get("role").asString()).isEqualTo(role.name());
        return new Staff(account, secret, session.get("accessToken").asString());
    }

    /** Calls staff sign-in. */
    protected HttpResponse<String> staffSignIn(String email, String password, String code) throws Exception {
        return call("POST", "/api/v1/admin/auth/sign-in", Map.of("email", email, "password", password, "code", code),
                null);
    }

    /** The code an authenticator app shows right now. */
    protected static String currentCode(byte[] secret) {
        return Totp.codeAt(secret, Totp.stepAt(Instant.now()));
    }

    /** Calls the admin API with a staff token. */
    protected HttpResponse<String> admin(Staff staff, String method, String path, Object body) throws Exception {
        return call(method, "/api/v1/admin" + path, body, staff.token());
    }

    /** Runs an admin action that must succeed with 204. */
    protected void adminAction(Staff staff, String path, Object body) throws Exception {
        HttpResponse<String> response = admin(staff, "POST", path, body);
        assertThat(response.statusCode()).as(path + " " + response.body()).isEqualTo(204);
    }

    /** Reads from the admin API, expecting 200. */
    protected JsonNode adminRead(Staff staff, String path) throws Exception {
        HttpResponse<String> response = admin(staff, "GET", path, null);
        assertThat(response.statusCode()).as(path + " " + response.body()).isEqualTo(200);
        return body(response);
    }

    /** Reports something as a user and returns the status. */
    protected int report(TestAccount reporter, String type, UUID targetId, String username, String reason)
            throws Exception {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("targetType", type);
        if (targetId != null) {
            body.put("targetId", targetId.toString());
        }
        if (username != null) {
            body.put("username", username);
        }
        body.put("reason", reason);
        return call("POST", "/api/v1/reports", body, reporter.accessToken()).statusCode();
    }

    /** Counts audit entries for an action, actor and target. */
    protected int auditCount(String action, UUID actorId, Object targetId) {
        return jdbc.sql("""
                SELECT count(*) FROM audit_log
                WHERE action = :action AND actor_id IS NOT DISTINCT FROM :actor AND target_id = :target
                """)
                .param("action", action)
                .param("actor", actorId)
                .param("target", targetId.toString())
                .query(Integer.class)
                .single();
    }

    /** The statuses of the reports on a target. */
    protected java.util.List<String> reportStatuses(String type, UUID targetId) {
        return jdbc.sql("SELECT status FROM reports WHERE target_type = :type AND target_id = :id ORDER BY created_at")
                .param("type", type).param("id", targetId).query(String.class).list();
    }

    /** Decodes Base32 (RFC 4648, no padding), as an authenticator app does. */
    protected static byte[] base32(String text) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int buffer = 0;
        int bits = 0;
        for (char c : text.toCharArray()) {
            buffer = (buffer << 5) | alphabet.indexOf(c);
            bits += 5;
            if (bits >= 8) {
                out.write((buffer >> (bits - 8)) & 0xff);
                bits -= 8;
            }
        }
        return out.toByteArray();
    }
}
