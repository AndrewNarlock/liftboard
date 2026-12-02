package com.liftboard.users.service;

import com.liftboard.common.account.PersonalDataContributor;
import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.common.account.AccountDeletedEvent;
import com.liftboard.users.domain.FollowChanged;
import com.liftboard.users.domain.Person;
import com.liftboard.users.repository.SocialQueries;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The follow graph's part in account deletion and data export. A deleted account's follows,
 * requests, declines and blocks are removed at once, and the other people's counts are recounted.
 */
@Component
public class SocialAccountData implements PersonalDataContributor {

    private static final int EXPORT_PAGE = 500;

    private final SocialQueries social;
    private final OutboxWriter outbox;

    /**
     * Creates the component.
     *
     * @param social follow and block records
     * @param outbox announces removed follows
     */
    public SocialAccountData(SocialQueries social, OutboxWriter outbox) {
        this.social = social;
        this.outbox = outbox;
    }

    /**
     * Removes the deleted account from the follow graph, inside the deleting transaction.
     *
     * @param event the deletion
     */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        for (FollowChanged removed : social.deleteAllFor(event.userId())) {
            outbox.append(FollowChanged.EVENT_TYPE, removed);
        }
    }

    @Override
    public String sectionName() {
        return "social";
    }

    @Override
    @Transactional(readOnly = true)
    public Object exportFor(UUID userId) {
        return new ExportedSocial(
                all((after, rows) -> social.following(userId, userId, after, rows)),
                all((after, rows) -> social.followers(userId, userId, after, rows)),
                all((after, rows) -> social.requests(userId, after, rows)),
                all((after, rows) -> social.blocked(userId, after, rows)));
    }

    private static List<ExportedPerson> all(BiFunction<KeysetCursor, Integer, List<Person>> page) {
        List<ExportedPerson> out = new ArrayList<>();
        KeysetCursor after = null;
        while (true) {
            List<Person> rows = page.apply(after, EXPORT_PAGE);
            rows.forEach(p -> out.add(new ExportedPerson(p.username(), p.since())));
            if (rows.size() < EXPORT_PAGE) {
                return out;
            }
            after = new KeysetCursor("export", rows.getLast().since(), rows.getLast().id());
        }
    }

    /**
     * The follow graph in the export.
     *
     * @param following people the user follows
     * @param followers people who follow the user
     * @param followRequests people asking to follow the user
     * @param blocked people the user blocked
     */
    public record ExportedSocial(List<ExportedPerson> following, List<ExportedPerson> followers,
            List<ExportedPerson> followRequests, List<ExportedPerson> blocked) {
    }

    /**
     * One person in the export.
     *
     * @param username their current username
     * @param since when the follow, request or block was made
     */
    public record ExportedPerson(String username, Instant since) {
    }
}
