package com.liftboard.common.web;

/**
 * Facts about the device making a request, passed from controllers to services so services never
 * need servlet types.
 *
 * @param ipAddress the client's IP address as seen after trusted proxies, never {@code null}
 * @param userAgent the {@code User-Agent} header, trimmed to 200 characters, or {@code null}
 */
public record ClientInfo(String ipAddress, String userAgent) {

    /** Longest user agent kept; the rest is cut off. */
    public static final int MAX_USER_AGENT = 200;

    /** Normalizes the values. */
    public ClientInfo {
        ipAddress = ipAddress == null || ipAddress.isBlank() ? "unknown" : ipAddress;
        if (userAgent != null) {
            userAgent = userAgent.strip();
            if (userAgent.isEmpty()) {
                userAgent = null;
            } else if (userAgent.length() > MAX_USER_AGENT) {
                userAgent = userAgent.substring(0, MAX_USER_AGENT);
            }
        }
    }
}
