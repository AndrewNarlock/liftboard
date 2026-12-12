package com.liftboard.common.account;

import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Until subscriptions exist (Phase 8), nobody has Premium. The subscription feature replaces this
 * class with a {@link PremiumStatus} that reads verified store data.
 */
@Component
public class NoPremiumYet implements PremiumStatus {

    @Override
    public boolean isPremium(UUID userId) {
        return false;
    }
}
