package dev.relay.music.host

import platform.Foundation.NSRecursiveLock

internal actual fun newLock(): HostLock = object : HostLock {
    private val lock = NSRecursiveLock()
    override fun lock() = lock.lock()
    override fun unlock() = lock.unlock()
}
