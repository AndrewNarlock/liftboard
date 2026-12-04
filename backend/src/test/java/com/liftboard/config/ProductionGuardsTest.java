package com.liftboard.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.liftboard.common.email.LoggingEmailSender;
import com.liftboard.common.email.SmtpEmailSender;
import com.liftboard.common.email.SupportContact;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;

/** Production refuses to start with missing keys or development-only settings. */
class ProductionGuardsTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void productionNeedsBothKeys() {
        assertThatThrownBy(() -> new SecretKeysConfig().secretKeys(props(true, null, KEY, LiftboardProperties.Email.Mode.SMTP)))
                .hasMessageContaining("token-signing-key is required");
        assertThatThrownBy(() -> new SecretKeysConfig().secretKeys(props(true, KEY, " ", LiftboardProperties.Email.Mode.SMTP)))
                .hasMessageContaining("hmac-key is required");
    }

    @Test
    void keysMustBeBase64AndLongEnough() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        assertThatThrownBy(() -> SecretKeysConfig.load("k", "not base64!!", true)).hasMessageContaining("base64");
        assertThatThrownBy(() -> SecretKeysConfig.load("k", shortKey, true)).hasMessageContaining("32 bytes");
        assertThat(SecretKeysConfig.load("k", KEY, true)).hasSize(32);
    }

    @Test
    void developmentGetsRandomKeys() {
        byte[] a = SecretKeysConfig.load("k", null, false);
        byte[] b = SecretKeysConfig.load("k", "", false);
        assertThat(a).hasSize(32).isNotEqualTo(b);
    }

    @Test
    void productionRefusesLoggedEmails() {
        assertThatThrownBy(() -> new EmailConfig().emailSender(props(true, KEY, KEY, LiftboardProperties.Email.Mode.LOG),
                provider(null))).hasMessageContaining("development only");
    }

    @Test
    void smtpModeNeedsAMailServer() {
        assertThatThrownBy(() -> new EmailConfig().emailSender(props(false, null, null, LiftboardProperties.Email.Mode.SMTP),
                provider(null))).hasMessageContaining("spring.mail.host");
        assertThat(new EmailConfig().emailSender(props(false, null, null, LiftboardProperties.Email.Mode.SMTP),
                provider(mock(JavaMailSender.class)))).isInstanceOf(SmtpEmailSender.class);
        assertThat(new EmailConfig().emailSender(props(false, null, null, LiftboardProperties.Email.Mode.LOG),
                provider(null))).isInstanceOf(LoggingEmailSender.class);
    }

    @Test
    void productionNeedsARealSupportAddress() {
        assertThatThrownBy(() -> new EmailConfig().supportContact(props(true, KEY, KEY, LiftboardProperties.Email.Mode.SMTP,
                SupportContact.PLACEHOLDER))).hasMessageContaining("LIFTBOARD_SUPPORT_EMAIL");
        assertThat(new EmailConfig().supportContact(props(true, KEY, KEY, LiftboardProperties.Email.Mode.SMTP,
                "help@example.com")).appeal()).isEqualTo("To appeal, email help@example.com.");
        assertThat(new EmailConfig().supportContact(props(false, null, null, LiftboardProperties.Email.Mode.LOG,
                SupportContact.PLACEHOLDER)).isPlaceholder()).isTrue();
    }

    @Test
    void secretsNeverAppearInToString() {
        assertThat(new LiftboardProperties.Secrets(true, KEY, "k1", KEY, "").toString()).doesNotContain(KEY);
    }

    private static LiftboardProperties props(boolean required, String signing, String hmac,
            LiftboardProperties.Email.Mode mode) {
        return props(required, signing, hmac, mode, "support@example.com");
    }

    private static LiftboardProperties props(boolean required, String signing, String hmac,
            LiftboardProperties.Email.Mode mode, String support) {
        return new LiftboardProperties(new LiftboardProperties.Cors(List.of()),
                new LiftboardProperties.Secrets(required, signing, "k1", hmac, ""),
                new LiftboardProperties.Email(mode, "LiftBoard <no-reply@example.com>", support));
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<JavaMailSender> provider(JavaMailSender sender) {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        org.mockito.Mockito.when(provider.getIfAvailable()).thenReturn(sender);
        return provider;
    }
}
