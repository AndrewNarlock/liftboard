package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.common.email.EmailMessage;
import com.liftboard.integration.TestBeans.RecordingEmailSender;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * The email signup, login, refresh and logout flows over real HTTP and a real database, including
 * the attacks docs/security.md defends against: enumeration, brute force and token theft.
 */
class AuthFlowIT extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    // --- Signup ------------------------------------------------------------------------------

    @Test
    void signupEmailsACodeAndTheCodeCreatesTheAccountAndSignsIn() throws Exception {
        String email = newEmail();
        String username = newUsername();

        HttpResponse<String> started = call("POST", "/api/v1/auth/signup", signupForm(email, username), null);
        assertThat(started.statusCode()).isEqualTo(202);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE lower(email) = lower(?)", Long.class, email))
                .as("no account exists until the code is entered").isZero();

        String code = RecordingEmailSender.codeIn(emails.await(email, "Your LiftBoard code"));
        HttpResponse<String> verified = call("POST", "/api/v1/auth/signup/verify",
                Map.of("email", email.toUpperCase(), "code", code, "deviceName", "Test phone"), null);

        assertThat(verified.statusCode()).isEqualTo(201);
        JsonNode session = body(verified);
        assertThat(session.get("tokenType").asString()).isEqualTo("Bearer");
        assertThat(session.get("accessToken").asString()).isNotBlank();
        assertThat(session.get("refreshToken").asString()).hasSizeGreaterThanOrEqualTo(43);

        HttpResponse<String> me = call("GET", "/api/v1/users/me", null, session.get("accessToken").asString());
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(body(me).get("username").asString()).isEqualTo(username);
        assertThat(body(me).get("email").asString()).isEqualTo(email);
    }

    @Test
    void passwordsAreStoredOnlyAsArgon2idHashes() throws Exception {
        TestAccount account = signUp();

        String hash = jdbc.queryForObject(
                "SELECT password_hash FROM auth_identities WHERE user_id = ? AND provider = 'PASSWORD'",
                String.class, account.id());

        assertThat(hash).startsWith("$argon2id$v=19$m=19456,t=2,p=1$").doesNotContain(PASSWORD);
    }

    @Test
    void signingUpWithAnEmailThatHasAnAccountLooksTheSameButOnlyWarnsTheOwner() throws Exception {
        TestAccount existing = signUp();

        HttpResponse<String> response = call("POST", "/api/v1/auth/signup",
                signupForm(existing.email(), newUsername()), null);

        assertThat(response.statusCode()).isEqualTo(202);
        assertThat(response.body()).isEmpty();
        EmailMessage notice = emails.await(existing.email(), "Someone tried to sign up");
        assertThat(notice.body()).doesNotContainPattern("\\b\\d{6}\\b");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM signup_requests WHERE lower(email) = lower(?)",
                Long.class, existing.email())).isZero();
    }

    @Test
    void signupReportsEveryInvalidFieldAtOnce() throws Exception {
        Map<String, Object> form = new java.util.HashMap<>(signupForm(newEmail(), "ab"));
        form.put("password", "short");
        form.put("birthDate", LocalDate.now().minusYears(17).toString());

        HttpResponse<String> response = call("POST", "/api/v1/auth/signup", form, null);

        assertThat(response.statusCode()).isEqualTo(400);
        JsonNode body = body(response);
        assertThat(body.get("code").asString()).isEqualTo("VALIDATION_FAILED");
        assertThat(fields(body)).contains("username", "password", "birthDate");
    }

    @Test
    void signupRefusesCommonPasswordsAndTheUnconfirmedAdultBox() throws Exception {
        Map<String, Object> form = new java.util.HashMap<>(signupForm(newEmail(), newUsername()));
        form.put("password", "1234567890");
        form.put("confirmAdult", false);

        HttpResponse<String> response = call("POST", "/api/v1/auth/signup", form, null);

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(fields(body(response))).contains("confirmAdult");

        form.put("confirmAdult", true);
        HttpResponse<String> common = call("POST", "/api/v1/auth/signup", form, null);
        assertThat(common.statusCode()).isEqualTo(400);
        assertThat(fields(body(common))).containsExactly("password");
    }

    @Test
    void aTakenUsernameIsReportedAndTheAvailabilityCheckAgrees() throws Exception {
        TestAccount existing = signUp();

        HttpResponse<String> signup = call("POST", "/api/v1/auth/signup",
                signupForm(newEmail(), existing.username().toUpperCase()), null);
        HttpResponse<String> taken = call("GET",
                "/api/v1/auth/username-availability?username=" + existing.username(), null, null);
        HttpResponse<String> free = call("GET",
                "/api/v1/auth/username-availability?username=" + newUsername(), null, null);

        assertThat(signup.statusCode()).isEqualTo(400);
        assertThat(fields(body(signup))).containsExactly("username");
        assertThat(body(taken).get("available").asBoolean()).isFalse();
        assertThat(body(taken).get("reason").asString()).isEqualTo("is already taken");
        assertThat(body(free).get("available").asBoolean()).isTrue();
    }

    @Test
    void aWrongCodeIsRefusedAndFiveWrongCodesKillTheSignup() throws Exception {
        String email = newEmail();
        call("POST", "/api/v1/auth/signup", signupForm(email, newUsername()), null);
        String code = RecordingEmailSender.codeIn(emails.await(email, "Your LiftBoard code"));
        String wrong = code.equals("000000") ? "111111" : "000000";

        for (int i = 0; i < 5; i++) {
            HttpResponse<String> attempt = call("POST", "/api/v1/auth/signup/verify",
                    Map.of("email", email, "code", wrong), null);
            assertThat(attempt.statusCode()).isEqualTo(400);
            assertThat(body(attempt).get("code").asString()).isEqualTo("INVALID_CODE");
        }
        HttpResponse<String> correctButTooLate = call("POST", "/api/v1/auth/signup/verify",
                Map.of("email", email, "code", code), null);

        assertThat(correctButTooLate.statusCode()).isEqualTo(400);
        assertThat(body(correctButTooLate).get("detail").asString()).contains("Too many wrong attempts");
    }

    @Test
    void resendingReplacesTheCode() throws Exception {
        String email = newEmail();
        call("POST", "/api/v1/auth/signup", signupForm(email, newUsername()), null);
        String first = RecordingEmailSender.codeIn(emails.await(email, "Your LiftBoard code"));
        long before = emails.countTo(email);

        assertThat(call("POST", "/api/v1/auth/signup/resend", Map.of("email", email), null).statusCode())
                .isEqualTo(202);
        waitForEmailCount(email, before + 1);
        String second = RecordingEmailSender.codeIn(emails.latest(email, "Your LiftBoard code").orElseThrow());

        if (!first.equals(second)) {
            assertThat(call("POST", "/api/v1/auth/signup/verify", Map.of("email", email, "code", first), null)
                    .statusCode()).isEqualTo(400);
        }
        assertThat(call("POST", "/api/v1/auth/signup/verify", Map.of("email", email, "code", second), null)
                .statusCode()).isEqualTo(201);
    }

    @Test
    void verifyingAnEmailWithNoSignupGetsTheSameAnswerAsAWrongCode() throws Exception {
        HttpResponse<String> response = call("POST", "/api/v1/auth/signup/verify",
                Map.of("email", newEmail(), "code", "123456"), null);

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(body(response).get("code").asString()).isEqualTo("INVALID_CODE");
    }

    // --- Login -------------------------------------------------------------------------------

    @Test
    void loginWithTheRightPasswordStartsANewSession() throws Exception {
        TestAccount account = signUp();

        HttpResponse<String> response = call("POST", "/api/v1/auth/login",
                Map.of("email", account.email(), "password", PASSWORD), null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(body(response).get("userId").asString()).isEqualTo(account.id().toString());
    }

    @Test
    void aWrongPasswordAndAnUnknownEmailGetIdenticalAnswers() throws Exception {
        TestAccount account = signUp();

        HttpResponse<String> wrongPassword = call("POST", "/api/v1/auth/login",
                Map.of("email", account.email(), "password", "not the password"), null);
        HttpResponse<String> unknownEmail = call("POST", "/api/v1/auth/login",
                Map.of("email", newEmail(), "password", "not the password"), null);

        assertThat(wrongPassword.statusCode()).isEqualTo(401);
        assertThat(unknownEmail.statusCode()).isEqualTo(401);
        JsonNode a = body(wrongPassword);
        JsonNode b = body(unknownEmail);
        assertThat(a.get("code").asString()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(a.get("code")).isEqualTo(b.get("code"));
        assertThat(a.get("detail")).isEqualTo(b.get("detail"));
        assertThat(a.get("title")).isEqualTo(b.get("title"));
    }

    @Test
    void repeatedFailuresForOneEmailTriggerBackOffWithRetryAfter() throws Exception {
        TestAccount account = signUp();
        for (int i = 0; i < 6; i++) {
            assertThat(call("POST", "/api/v1/auth/login",
                    Map.of("email", account.email(), "password", "wrong password " + i), null).statusCode())
                    .isEqualTo(401);
        }

        HttpResponse<String> locked = call("POST", "/api/v1/auth/login",
                Map.of("email", account.email(), "password", PASSWORD), null);

        assertThat(locked.statusCode()).as("even the right password waits out the back-off").isEqualTo(429);
        assertThat(body(locked).get("code").asString()).isEqualTo("RATE_LIMITED");
        assertThat(Long.parseLong(locked.headers().firstValue("Retry-After").orElseThrow())).isBetween(1L, 30L);
    }

    @Test
    void backOffAppliesToEmailsWithoutAnAccountToo() throws Exception {
        String unknown = newEmail();
        for (int i = 0; i < 6; i++) {
            call("POST", "/api/v1/auth/login", Map.of("email", unknown, "password", "wrong password"), null);
        }

        HttpResponse<String> response = call("POST", "/api/v1/auth/login",
                Map.of("email", unknown, "password", "wrong password"), null);

        assertThat(response.statusCode()).as("same behaviour, so the lock reveals nothing").isEqualTo(429);
    }

    @Test
    void oneIpCannotTryMoreThanThirtyLoginsInFiveMinutes() throws Exception {
        int limited = 0;
        for (int i = 0; i < 31; i++) {
            // A different email each time, so only the per-IP limit can stop this.
            HttpResponse<String> response = call("POST", "/api/v1/auth/login",
                    Map.of("email", newEmail(), "password", "wrong password"), null);
            if (response.statusCode() == 429) {
                limited++;
            }
        }
        assertThat(limited).isEqualTo(1);
    }

    // --- Refresh and logout ------------------------------------------------------------------

    @Test
    void aRefreshTokenRotatesAndWorksOnlyOnce() throws Exception {
        TestAccount account = signUp();

        HttpResponse<String> first = call("POST", "/api/v1/auth/refresh",
                Map.of("refreshToken", account.refreshToken()), null);
        assertThat(first.statusCode()).isEqualTo(200);
        String next = body(first).get("refreshToken").asString();
        assertThat(next).isNotEqualTo(account.refreshToken());

        HttpResponse<String> second = call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", next), null);
        assertThat(second.statusCode()).isEqualTo(200);
    }

    @Test
    void reusingARotatedRefreshTokenRevokesTheWholeFamilyAndIsAudited() throws Exception {
        TestAccount victim = signUp();
        // The attacker stole the first token; the app refreshed with it, getting a new one.
        String stolen = victim.refreshToken();
        String appsCurrent = body(call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", stolen), null))
                .get("refreshToken").asString();

        HttpResponse<String> attackerTry = call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", stolen), null);
        HttpResponse<String> appTry = call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", appsCurrent), null);

        assertThat(attackerTry.statusCode()).isEqualTo(401);
        assertThat(appTry.statusCode()).as("the family is dead, so the thief gains nothing").isEqualTo(401);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_log WHERE action = 'REFRESH_TOKEN_REUSE' AND actor_id = ?",
                Long.class, victim.id())).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM refresh_tokens WHERE user_id = ? AND revoke_reason = 'REUSE'",
                Long.class, victim.id())).isEqualTo(2);
    }

    @Test
    void reuseRevokesOnlyThatFamilyNotOtherDevices() throws Exception {
        TestAccount account = signUp();
        String otherDevice = body(call("POST", "/api/v1/auth/login",
                Map.of("email", account.email(), "password", PASSWORD), null)).get("refreshToken").asString();
        call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", account.refreshToken()), null);
        call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", account.refreshToken()), null);

        assertThat(call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", otherDevice), null).statusCode())
                .isEqualTo(200);
    }

    @Test
    void refreshTokensAreStoredOnlyAsHashes() throws Exception {
        TestAccount account = signUp();

        List<byte[]> hashes = jdbc.queryForList("SELECT token_hash FROM refresh_tokens WHERE user_id = ?",
                byte[].class, account.id());

        assertThat(hashes).hasSize(1);
        assertThat(hashes.get(0)).hasSize(32)
                .isEqualTo(com.liftboard.common.crypto.Hashing.sha256(account.refreshToken()));
    }

    @Test
    void anUnknownRefreshTokenIsRefused() throws Exception {
        HttpResponse<String> response = call("POST", "/api/v1/auth/refresh",
                Map.of("refreshToken", "not-a-real-token-at-all-not-a-real-token-at-all"), null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(body(response).get("code").asString()).isEqualTo("UNAUTHENTICATED");
    }

    @Test
    void logoutEndsThatSessionOnly() throws Exception {
        TestAccount account = signUp();
        String otherDevice = body(call("POST", "/api/v1/auth/login",
                Map.of("email", account.email(), "password", PASSWORD), null)).get("refreshToken").asString();

        assertThat(call("POST", "/api/v1/auth/logout", Map.of("refreshToken", account.refreshToken()), null)
                .statusCode()).isEqualTo(204);

        assertThat(call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", account.refreshToken()), null)
                .statusCode()).isEqualTo(401);
        assertThat(call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", otherDevice), null).statusCode())
                .isEqualTo(200);
        assertThat(call("POST", "/api/v1/auth/logout", Map.of("refreshToken", account.refreshToken()), null)
                .statusCode()).as("logging out twice is fine").isEqualTo(204);
    }

    @Test
    void logoutEverywhereEndsEverySession() throws Exception {
        TestAccount account = signUp();
        String otherDevice = body(call("POST", "/api/v1/auth/login",
                Map.of("email", account.email(), "password", PASSWORD), null)).get("refreshToken").asString();

        assertThat(call("POST", "/api/v1/auth/logout-all", null, account.accessToken()).statusCode()).isEqualTo(204);

        assertThat(call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", account.refreshToken()), null)
                .statusCode()).isEqualTo(401);
        assertThat(call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", otherDevice), null).statusCode())
                .isEqualTo(401);
    }

    @Test
    void logoutEverywhereNeedsAnAccessToken() throws Exception {
        assertThat(call("POST", "/api/v1/auth/logout-all", null, null).statusCode()).isEqualTo(401);
    }

    // --- Password reset ----------------------------------------------------------------------

    @Test
    void passwordResetSetsTheNewPasswordAndSignsOutEveryDevice() throws Exception {
        TestAccount account = signUp();
        String newPassword = "a brand new passphrase";

        assertThat(call("POST", "/api/v1/auth/password-reset", Map.of("email", account.email()), null).statusCode())
                .isEqualTo(202);
        String code = RecordingEmailSender.codeIn(emails.await(account.email(), "password reset code"));
        HttpResponse<String> confirmed = call("POST", "/api/v1/auth/password-reset/confirm",
                Map.of("email", account.email(), "code", code, "newPassword", newPassword), null);

        assertThat(confirmed.statusCode()).isEqualTo(204);
        assertThat(call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", account.refreshToken()), null)
                .statusCode()).as("old sessions are revoked").isEqualTo(401);
        assertThat(call("POST", "/api/v1/auth/login", Map.of("email", account.email(), "password", PASSWORD), null)
                .statusCode()).isEqualTo(401);
        assertThat(call("POST", "/api/v1/auth/login", Map.of("email", account.email(), "password", newPassword), null)
                .statusCode()).isEqualTo(200);
        emails.await(account.email(), "password was changed");
        assertThat(call("POST", "/api/v1/auth/password-reset/confirm",
                Map.of("email", account.email(), "code", code, "newPassword", "yet another passphrase"), null)
                .statusCode()).as("the code works once").isEqualTo(400);
    }

    @Test
    void passwordResetForAnUnknownEmailLooksTheSameAndSendsNothing() throws Exception {
        String unknown = newEmail();

        HttpResponse<String> response = call("POST", "/api/v1/auth/password-reset", Map.of("email", unknown), null);
        HttpResponse<String> confirm = call("POST", "/api/v1/auth/password-reset/confirm",
                Map.of("email", unknown, "code", "123456", "newPassword", "a brand new passphrase"), null);

        assertThat(response.statusCode()).isEqualTo(202);
        assertThat(confirm.statusCode()).isEqualTo(400);
        assertThat(body(confirm).get("code").asString()).isEqualTo("INVALID_CODE");
        Thread.sleep(200);
        assertThat(emails.countTo(unknown)).isZero();
    }

    @Test
    void aNewResetCodeReplacesTheOldOne() throws Exception {
        TestAccount account = signUp();
        call("POST", "/api/v1/auth/password-reset", Map.of("email", account.email()), null);
        String first = RecordingEmailSender.codeIn(emails.await(account.email(), "password reset code"));
        long before = emails.countTo(account.email());
        call("POST", "/api/v1/auth/password-reset", Map.of("email", account.email()), null);
        waitForEmailCount(account.email(), before + 1);
        String second = RecordingEmailSender.codeIn(emails.latest(account.email(), "password reset code").orElseThrow());

        if (!first.equals(second)) {
            assertThat(call("POST", "/api/v1/auth/password-reset/confirm",
                    Map.of("email", account.email(), "code", first, "newPassword", "a brand new passphrase"), null)
                    .statusCode()).isEqualTo(400);
        }
        assertThat(call("POST", "/api/v1/auth/password-reset/confirm",
                Map.of("email", account.email(), "code", second, "newPassword", "a brand new passphrase"), null)
                .statusCode()).isEqualTo(204);
    }

    @Test
    void codesAreStoredOnlyAsHmacs() throws Exception {
        String email = newEmail();
        call("POST", "/api/v1/auth/signup", signupForm(email, newUsername()), null);
        String code = RecordingEmailSender.codeIn(emails.await(email, "Your LiftBoard code"));

        byte[] stored = jdbc.queryForObject("SELECT code_hash FROM signup_requests WHERE lower(email) = lower(?)",
                byte[].class, email);

        assertThat(stored).hasSize(32);
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain(code);
        assertThat(stored).isNotEqualTo(com.liftboard.common.crypto.Hashing.sha256(code));
    }

    private void waitForEmailCount(String to, long count) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (emails.countTo(to) < count && System.currentTimeMillis() < deadline) {
            Thread.sleep(25);
        }
        assertThat(emails.countTo(to)).isGreaterThanOrEqualTo(count);
    }

    private static List<String> fields(JsonNode problem) {
        List<String> fields = new java.util.ArrayList<>();
        problem.get("errors").forEach(e -> fields.add(e.get("field").asString()));
        return fields;
    }
}
