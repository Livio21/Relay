package dev.relay.music.host

import java.util.concurrent.locks.ReentrantLock

internal actual fun newLock(): HostLock = object : ReentrantLock(), HostLock {}
