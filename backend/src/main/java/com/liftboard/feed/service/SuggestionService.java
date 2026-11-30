package com.liftboard.feed.service;

import com.liftboard.feed.repository.FeedQueries;
import com.liftboard.feed.service.FeedViews.SuggestionView;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Lifters at your gyms" (docs/PLAN.md section 14.5): public lifters who lift where the caller has,
 * most lifts there first. One indexed query; no contact book is uploaded.
 */
@Service
@Transactional(readOnly = true)
public class SuggestionService {

    /** The most suggestions returned. */
    public static final int LIMIT = 20;

    private final FeedQueries queries;
    private final PostViewMapper mapper;

    /**
     * Creates the service.
     *
     * @param queries the suggestion query
     * @param mapper author views
     */
    public SuggestionService(FeedQueries queries, PostViewMapper mapper) {
        this.queries = queries;
        this.mapper = mapper;
    }

    /**
     * Suggests lifters for the caller to follow. Leaves out people the caller follows or asked to
     * follow, people in a block with the caller, followers-only profiles, and lifters who turned off
     * "appear on gym leaderboards" (so a suggestion never reveals where they lift).
     *
     * @param viewerId the caller
     * @return at most {@value #LIMIT} lifters; empty if the caller has logged no lifts
     */
    public List<SuggestionView> suggest(UUID viewerId) {
        return queries.suggestions(viewerId, LIMIT).stream()
                .map(s -> new SuggestionView(mapper.author(s.username(), s.displayName(), s.avatarKey()),
                        s.liftsAtYourGyms()))
                .toList();
    }
}
