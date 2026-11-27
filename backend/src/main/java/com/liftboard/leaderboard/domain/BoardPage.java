package com.liftboard.leaderboard.domain;

import java.util.List;

/**
 * One page of a board.
 *
 * @param entries the rows, best first
 * @param next where the next page starts, or {@code null} on the last page
 * @param viewer the viewer's own row with its rank, read in the same query; {@code null} when the
 *     query has no viewer or the viewer is not on the board
 */
public record BoardPage(List<BoardEntry> entries, BoardCursor next, BoardEntry viewer) {

    /** Copies the list. */
    public BoardPage {
        entries = List.copyOf(entries);
    }
}
