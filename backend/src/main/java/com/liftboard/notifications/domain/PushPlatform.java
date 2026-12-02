package com.liftboard.notifications.domain;

/** The phone platform a push token belongs to. Stored by name. */
public enum PushPlatform {
    /** Android, delivered by Expo through Firebase Cloud Messaging. */
    ANDROID,
    /** iOS, delivered by Expo through Apple Push Notification service. */
    IOS
}
