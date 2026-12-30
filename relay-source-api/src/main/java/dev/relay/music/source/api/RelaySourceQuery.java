package dev.relay.music.source.api;

/**
 * What someone is looking for, for sources that implement {@link RelaySourceSearch}.
 *
 * <p>Exactly one of the four is set: {@link #getText()} when the words may be anywhere, or the
 * one field the person chose to search in. None of them carries a prefix such as
 * {@code title:}.</p>
 */
public final class RelaySourceQuery {
    private final String text;
    private final String title;
    private final String artist;
    private final String album;

    public RelaySourceQuery(String text, String title, String artist, String album) {
        this.text = text;
        this.title = title;
        this.artist = artist;
        this.album = album;
    }

    /** Words that may be in the title, the artist or the album, or null. */
    public String getText() {
        return text;
    }

    /** Words from the title only, or null. */
    public String getTitle() {
        return title;
    }

    /** Words from the artist's name only, or null. */
    public String getArtist() {
        return artist;
    }

    /** Words from the album's name only, or null. */
    public String getAlbum() {
        return album;
    }
}
