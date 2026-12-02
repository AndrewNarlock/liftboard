package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.auth.domain.StaffRole;
import com.liftboard.auth.domain.Totp;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Staff sign-in for the admin page and the separation between staff and app tokens
 * (docs/PLAN.md section 7: moderator roles need a second factor and are limited to the admin page;
 * docs/adr/0016).
 */
class StaffAccessIT extends ModerationTestSupport {

    @Test
    void aModeratorSignsInWithPasswordAndCodeAndReachesTheAdminApi() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        assertThat(adminRead(moderator, "/me").get("role").asString()).isEqualTo("MODERATOR");
        assertThat(adminRead(moderator, "/overview").has("openReports")).isTrue();
        assertThat(auditCount("STAFF_SIGNED_IN", moderator.account().id(), moderator.account().id())).isEqualTo(1);
    }

    @Test
    void everyFailureGetsTheSameAnswer() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        TestAccount notStaff = signUp();
        String wrongCode = Totp.codeAt(moderator.secret(), Totp.stepAt(Instant.now()) + 5);

        HttpResponse<String> badCode = staffSignIn(moderator.account().email(), PASSWORD, wrongCode);
        HttpResponse<String> badPassword = staffSignIn(moderator.account().email(), "wrong password!",
                currentCode(moderator.secret()));
        HttpResponse<String> notStaffAccount = staffSignIn(notStaff.email(), PASSWORD, "123456");
        HttpResponse<String> unknown = staffSignIn(newEmail(), PASSWORD, "123456");

        for (HttpResponse<String> response : java.util.List.of(badCode, badPassword, notStaffAccount, unknown)) {
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(body(response).get("code").asString()).isEqualTo("INVALID_CREDENTIALS");
            assertThat(body(response).get("detail").asString()).isEqualTo("The email, password or code is incorrect.");
        }
        // Failures on a staff account are audited; nothing is written for anyone else.
        assertThat(auditCount("STAFF_SIGN_IN_FAILED", null, moderator.account().id())).isEqualTo(2);
        assertThat(auditCount("STAFF_SIGN_IN_FAILED", null, notStaff.id())).isZero();
    }

    @Test
    void aCodeWorksOnlyOnce() throws Exception {
        TestAccount account = signUp();
        byte[] secret = base32(staffDirectory.grant(account.username(), StaffRole.MODERATOR).secretBase32());
        String code = currentCode(secret);
        assertThat(staffSignIn(account.email(), PASSWORD, code).statusCode()).isEqualTo(200);
        assertThat(staffSignIn(account.email(), PASSWORD, code).statusCode()).isEqualTo(401);
    }

    @Test
    void anAppTokenNeverReachesTheAdminApiAndAStaffTokenNeverReachesTheApp() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        TestAccount user = signUp();
        assertThat(call("GET", "/api/v1/admin/overview", null, user.accessToken()).statusCode()).isEqualTo(403);
        // Even the moderator's own app token does not open the admin API: only a staff token does.
        assertThat(call("GET", "/api/v1/admin/overview", null, moderator.account().accessToken()).statusCode())
                .isEqualTo(403);
        assertThat(call("GET", "/api/v1/users/me", null, moderator.token()).statusCode()).isEqualTo(403);
        assertThat(call("POST", "/api/v1/posts", Map.of("body", "hello"), moderator.token()).statusCode())
                .isEqualTo(403);
    }

    @Test
    void onlyAdminsReadTheAuditLog() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        Staff admin = staff(StaffRole.ADMIN);
        assertThat(admin(moderator, "GET", "/audit-log", null).statusCode()).isEqualTo(403);
        assertThat(adminRead(admin, "/audit-log").get("entries").isArray()).isTrue();
        assertThat(adminRead(admin, "/overview").has("flaggedLifts")).isTrue();
    }

    @Test
    void revokingStaffEndsTheStaffTokenAtOnce() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        assertThat(admin(moderator, "GET", "/overview", null).statusCode()).isEqualTo(200);
        assertThat(staffDirectory.revoke(moderator.account().username())).isTrue();
        assertThat(admin(moderator, "GET", "/overview", null).statusCode()).isEqualTo(401);
        assertThat(auditCount("STAFF_REVOKED", null, moderator.account().id())).isEqualTo(1);
        // The app account itself keeps working.
        assertThat(call("GET", "/api/v1/users/me", null, moderator.account().accessToken()).statusCode())
                .isEqualTo(200);
    }

    @Test
    void aDemotedAdminLosesAdminAccessAtOnce() throws Exception {
        Staff admin = staff(StaffRole.ADMIN);
        assertThat(admin(admin, "GET", "/audit-log", null).statusCode()).isEqualTo(200);
        staffDirectory.grant(admin.account().username(), StaffRole.MODERATOR);
        // The token still claims ADMIN, but the account no longer has it.
        assertThat(admin(admin, "GET", "/audit-log", null).statusCode()).isEqualTo(401);
    }

    @Test
    void aSecretTheServerCannotDecryptFailsLikeAWrongCode() throws Exception {
        TestAccount account = signUp();
        byte[] secret = base32(staffDirectory.grant(account.username(), StaffRole.MODERATOR).secretBase32());
        // As if the server's HMAC key had changed since the role was granted.
        byte[] garbage = new byte[48];
        new java.security.SecureRandom().nextBytes(garbage);
        jdbc.sql("UPDATE staff_members SET totp_secret = :s WHERE user_id = :id")
                .param("s", garbage).param("id", account.id()).update();

        HttpResponse<String> response = staffSignIn(account.email(), PASSWORD, currentCode(secret));

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(body(response).get("code").asString()).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void theTotpSecretIsStoredEncrypted() throws Exception {
        TestAccount account = signUp();
        String secret = staffDirectory.grant(account.username(), StaffRole.MODERATOR).secretBase32();
        byte[] stored = jdbc.sql("SELECT totp_secret FROM staff_members WHERE user_id = :id")
                .param("id", account.id()).query(byte[].class).single();
        assertThat(stored).isNotEqualTo(base32(secret));
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain(secret);
    }

}
