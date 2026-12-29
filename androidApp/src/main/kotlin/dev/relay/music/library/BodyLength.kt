package dev.relay.music.library

import java.net.HttpURLConnection

/** The length the server gives, or -1. `contentLengthLong` is missing on Android 6. */
internal val HttpURLConnection.bodyLength: Long
    get() = getHeaderField("Content-Length")?.trim()?.toLongOrNull() ?: -1L
