package dev.relay.music.host

/** How far this device's clock was ahead of UTC at [epochMs], so days before the clocks changed stay right. */
internal expect fun utcOffsetMs(epochMs: Long): Long

/** The day on this device's calendar that [epochMs] falls on, counted from January 1, 1970. */
internal fun localDay(epochMs: Long): Long = (epochMs + utcOffsetMs(epochMs)).floorDiv(24 * 60 * 60 * 1000L)
