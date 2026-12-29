package dev.relay.music.host

/** Lets one thread at a time through; the thread that holds it may take it again. */
interface HostLock {
    fun lock()
    fun unlock()
}

internal expect fun newLock(): HostLock

internal inline fun <T> HostLock.holding(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}
