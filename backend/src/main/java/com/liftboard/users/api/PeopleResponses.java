package com.liftboard.users.api;

import com.liftboard.users.service.ProfileViews.PeoplePage;
import com.liftboard.users.service.ProfileViews.PersonView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Lists of people as the API returns them. */
public final class PeopleResponses {

    private PeopleResponses() {
    }

    /**
     * A lifter in a list. Holds nothing private.
     *
     * @param username the username; open their profile with it
     * @param displayName the display name
     * @param avatarUrl a short-lived signed URL of the avatar; may be relative to the API base URL
     */
    @Schema(name = "Person")
    public record PersonResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String username,
            String displayName,
            String avatarUrl) {

        static PersonResponse from(PersonView p) {
            return new PersonResponse(p.username(), p.displayName(), p.avatarUrl());
        }
    }

    /**
     * One page of a list of people.
     *
     * @param people newest first
     * @param nextCursor pass as {@code cursor} for the next page; absent on the last page
     */
    @Schema(name = "PeoplePage")
    public record PeoplePageResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PersonResponse> people,
            String nextCursor) {

        static PeoplePageResponse from(PeoplePage page) {
            return new PeoplePageResponse(page.people().stream().map(PersonResponse::from).toList(), page.nextCursor());
        }
    }

    /**
     * People found by a search, best match first.
     *
     * @param people at most 20
     */
    @Schema(name = "PeopleSearchResult")
    public record PeopleSearchResponse(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PersonResponse> people) {

        static PeopleSearchResponse from(List<PersonView> people) {
            return new PeopleSearchResponse(people.stream().map(PersonResponse::from).toList());
        }
    }
}
