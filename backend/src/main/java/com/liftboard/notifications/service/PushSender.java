package com.liftboard.notifications.service;

import com.liftboard.notifications.domain.PushMessages.PushMessage;
import java.util.List;

/**
 * Delivers pushes to devices. {@link ExpoPushSender} uses Expo's push service; {@link LoggingPushSender}
 * only logs, for development and tests.
 */
public interface PushSender {

    /**
     * Sends one message to devices.
     *
     * @param tokens Expo push tokens
     * @param message the message
     * @return the tokens the push service says no longer exist, to forget
     */
    List<String> send(List<String> tokens, PushMessage message);
}
