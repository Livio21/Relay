package dev.relay.music.source.api;

/**
 * Optional source capability: a search that is told which field to look in.
 *
 * <p>When a source implements this next to {@link RelaySource}, Relay calls
 * {@link #find(RelaySourceQuery, int)} for every search with words in it, and no longer calls
 * {@link RelaySource#search(String, int)} with a {@code title:}, {@code artist:} or
 * {@code album:} prefix. An empty search still goes to {@code search("", page)}.</p>
 *
 * <p>This is additive: sources without it keep working as they do.</p>
 */
public interface RelaySourceSearch {
    /**
     * Runs on a background thread, under the same limits as {@link RelaySource#search(String, int)}.
     * Return the best match first; Relay keeps that order among songs that fit equally well.
     *
     * @param page 1 for the first page
     */
    RelaySourcePage find(RelaySourceQuery query, int page);
}
