package com.liftboard.users.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.media.service.MediaUrls;
import com.liftboard.users.domain.Person;
import com.liftboard.users.repository.SocialQueries;
import com.liftboard.users.service.ProfileViews.ActivityAccess;
import com.liftboard.users.service.ProfileViews.PeoplePage;
import com.liftboard.users.service.ProfileViews.PersonView;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lists of people (docs/PLAN.md section 14.4): followers, following, friends, follow requests,
 * blocked accounts and username search. Each list is cursor-paginated, newest first, and leaves
 * out deleted accounts and anyone in a block with the caller. Another person's follower lists are
 * part of their activity, so a followers-only profile shows them only to accepted followers.
 */
@Service
@Transactional(readOnly = true)
public class PeopleService {

    /** Rows per page when the app does not ask for a number. */
    public static final int DEFAULT_PAGE_SIZE = 20;
    /** The most rows one page returns. */
    public static final int MAX_PAGE_SIZE = 50;
    /** Shortest search text. */
    public static final int MIN_SEARCH = 2;
    /** Longest search text. */
    public static final int MAX_SEARCH = 30;

    private final ProfileService profiles;
    private final SocialQueries social;
    private final MediaUrls mediaUrls;

    /**
     * Creates the service.
     *
     * @param profiles who may see whose lists
     * @param social the lists
     * @param mediaUrls signs avatar URLs
     */
    public PeopleService(ProfileService profiles, SocialQueries social, MediaUrls mediaUrls) {
        this.profiles = profiles;
        this.social = social;
        this.mediaUrls = mediaUrls;
    }

    /**
     * Lists someone's followers.
     *
     * @param viewerId the caller
     * @param username whose followers
     * @param cursor where the previous page ended, or {@code null}
     * @param limit rows per page, or {@code null} for the default
     * @return one page
     * @throws ApiException {@code NOT_FOUND} for an unknown or blocked user; {@code FORBIDDEN} for a
     *     followers-only profile the caller does not follow; {@code VALIDATION_FAILED} for a bad
     *     cursor or limit
     */
    public PeoplePage followers(UUID viewerId, String username, String cursor, Integer limit) {
        UUID owner = visibleOwner(viewerId, username);
        return page("fol", cursor, limit, (after, rows) -> social.followers(owner, viewerId, after, rows));
    }

    /**
     * Lists the people someone follows.
     *
     * @param viewerId the caller
     * @param username whose follows
     * @param cursor where the previous page ended, or {@code null}
     * @param limit rows per page, or {@code null} for the default
     * @return one page
     * @throws ApiException as for {@link #followers}
     */
    public PeoplePage following(UUID viewerId, String username, String cursor, Integer limit) {
        UUID owner = visibleOwner(viewerId, username);
        return page("fng", cursor, limit, (after, rows) -> social.following(owner, viewerId, after, rows));
    }

    /**
     * Lists the caller's friends: people they follow who follow them back.
     *
     * @param viewerId the caller
     * @param cursor where the previous page ended, or {@code null}
     * @param limit rows per page, or {@code null} for the default
     * @return one page
     * @throws ApiException {@code VALIDATION_FAILED} for a bad cursor or limit
     */
    public PeoplePage friends(UUID viewerId, String cursor, Integer limit) {
        return page("frd", cursor, limit, (after, rows) -> social.friends(viewerId, after, rows));
    }

    /**
     * Lists requests waiting for the caller to accept or decline.
     *
     * @param viewerId the caller
     * @param cursor where the previous page ended, or {@code null}
     * @param limit rows per page, or {@code null} for the default
     * @return one page
     * @throws ApiException {@code VALIDATION_FAILED} for a bad cursor or limit
     */
    public PeoplePage requests(UUID viewerId, String cursor, Integer limit) {
        return page("req", cursor, limit, (after, rows) -> social.requests(viewerId, after, rows));
    }

    /**
     * Lists the people the caller blocked, so they can unblock them.
     *
     * @param viewerId the caller
     * @param cursor where the previous page ended, or {@code null}
     * @param limit rows per page, or {@code null} for the default
     * @return one page
     * @throws ApiException {@code VALIDATION_FAILED} for a bad cursor or limit
     */
    public PeoplePage blocked(UUID viewerId, String cursor, Integer limit) {
        return page("blk", cursor, limit, (after, rows) -> social.blocked(viewerId, after, rows));
    }

    /**
     * Finds people by part of a username or display name: public profiles and people the caller
     * follows, best matches first, at most {@value #DEFAULT_PAGE_SIZE}.
     *
     * @param viewerId the caller, who is never in the results
     * @param text what was typed
     * @return the matches; not paginated
     * @throws ApiException {@code VALIDATION_FAILED} if the text is shorter than
     *     {@value #MIN_SEARCH} or longer than {@value #MAX_SEARCH} characters
     */
    public List<PersonView> search(UUID viewerId, String text) {
        String q = text == null ? "" : text.strip();
        if (q.length() < MIN_SEARCH || q.length() > MAX_SEARCH) {
            throw invalid("q", "must be " + MIN_SEARCH + " to " + MAX_SEARCH + " characters");
        }
        return social.search(viewerId, q, DEFAULT_PAGE_SIZE).stream().map(this::view).toList();
    }

    private UUID visibleOwner(UUID viewerId, String username) {
        ActivityAccess access = profiles.activityAccess(viewerId, username);
        if (!access.visible()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "This profile is private.");
        }
        return access.userId();
    }

    private PeoplePage page(String kind, String cursor, Integer limit,
            BiFunction<KeysetCursor, Integer, List<Person>> load) {
        int rows = limit == null ? DEFAULT_PAGE_SIZE : limit;
        if (rows < 1 || rows > MAX_PAGE_SIZE) {
            throw invalid("limit", "must be between 1 and " + MAX_PAGE_SIZE);
        }
        KeysetCursor after;
        try {
            after = KeysetCursor.decodeOptional(kind, cursor);
        } catch (IllegalArgumentException e) {
            throw invalid("cursor", "is not valid");
        }
        // One row more than the page, to know whether there is a next page.
        List<Person> found = load.apply(after, rows + 1);
        boolean more = found.size() > rows;
        List<Person> people = more ? found.subList(0, rows) : found;
        String next = more ? new KeysetCursor(kind, people.getLast().since(), people.getLast().id()).encode() : null;
        return new PeoplePage(people.stream().map(this::view).toList(), next);
    }

    private PersonView view(Person p) {
        return new PersonView(p.username(), p.displayName(), mediaUrls.signedUrl(p.avatarKey()));
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The request was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }
}
