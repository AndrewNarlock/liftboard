package com.liftboard.config;

import com.liftboard.common.email.EmailSender;
import com.liftboard.common.email.LoggingEmailSender;
import com.liftboard.common.email.SmtpEmailSender;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/** Chooses how email is delivered, from {@code liftboard.email.mode}. */
@Configuration(proxyBeanMethods = false)
public class EmailConfig {

    /**
     * Builds the email sender.
     *
     * @param properties the application settings
     * @param mailSender Spring's SMTP client, present when {@code spring.mail.host} is set
     * @return the sender for the configured mode
     * @throws IllegalStateException if production is configured to log emails, or SMTP mode has no
     *     mail server configured
     */
    @Bean
    public EmailSender emailSender(LiftboardProperties properties, ObjectProvider<JavaMailSender> mailSender) {
        LiftboardProperties.Email email = properties.email();
        if (email.mode() == LiftboardProperties.Email.Mode.LOG) {
            if (properties.secrets().required()) {
                throw new IllegalStateException(
                        "liftboard.email.mode=log is for development only; production must use smtp");
            }
            return new LoggingEmailSender();
        }
        JavaMailSender smtp = mailSender.getIfAvailable();
        if (smtp == null) {
            throw new IllegalStateException("liftboard.email.mode=smtp needs spring.mail.host and its settings");
        }
        return new SmtpEmailSender(smtp, email.from());
    }
}
