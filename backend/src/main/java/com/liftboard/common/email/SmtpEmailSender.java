package com.liftboard.common.email;

import java.util.Objects;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Sends email through an SMTP server, such as a transactional email provider's free tier.
 * Connection settings come from Spring Boot's {@code spring.mail.*} properties.
 */
public class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailSender;
    private final String from;

    /**
     * Creates the sender.
     *
     * @param mailSender Spring's configured SMTP client
     * @param from the sender address, for example {@code LiftBoard <no-reply@example.com>}
     */
    public SmtpEmailSender(JavaMailSender mailSender, String from) {
        this.mailSender = Objects.requireNonNull(mailSender, "mailSender");
        this.from = Objects.requireNonNull(from, "from");
    }

    @Override
    public void send(EmailMessage message) {
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(message.to());
        mail.setSubject(message.subject());
        mail.setText(message.body());
        mailSender.send(mail);
    }
}
