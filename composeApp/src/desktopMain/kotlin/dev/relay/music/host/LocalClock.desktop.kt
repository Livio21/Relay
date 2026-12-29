package dev.relay.music.host

import java.util.TimeZone

internal actual fun utcOffsetMs(epochMs: Long): Long = TimeZone.getDefault().getOffset(epochMs).toLong()
