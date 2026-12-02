package com.liftboard.notifications.service;

import com.liftboard.notifications.domain.PushMessages.PushMessage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Logs pushes instead of sending them (development without a phone, and tests). Keeps the last
 * messages so tests can check them. Never logs the message text, which can hold someone's comment.
 */
public class LoggingPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingPushSender.class);
    private static final int KEPT = 200;

    private final List<Sent> sent = Collections.synchronizedList(new ArrayList<>());

    @Override
    public List<String> send(List<String> tokens, PushMessage message) {
        log.info("PUSH (not sent) to {} device(s), {} notification(s)", tokens.size(), message.count());
        synchronized (sent) {
            sent.add(new Sent(List.copyOf(tokens), message));
            if (sent.size() > KEPT) {
                sent.removeFirst();
            }
        }
        return List.of();
    }

    /**
     * Returns the pushes "sent" to a token, oldest first.
     *
     * @param token an Expo push token
     * @return the messages
     */
    public List<PushMessage> sentTo(String token) {
        synchronized (sent) {
            return sent.stream().filter(s -> s.tokens().contains(token)).map(Sent::message).toList();
        }
    }

    /** One logged push. */
    private record Sent(List<String> tokens, PushMessage message) {
    }
}
