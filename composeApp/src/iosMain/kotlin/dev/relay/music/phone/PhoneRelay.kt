package dev.relay.music.phone

import okio.SYSTEM
import okio.FileSystem
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.window.ComposeUIViewController
import dev.relay.music.HostFeature
import dev.relay.music.ui.RelayColors
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.haptics.resolveHaptic
import dev.relay.music.host.LocalHost
import dev.relay.music.host.LocalPlayerEngine
import dev.relay.music.host.LocalRelay
import dev.relay.music.host.LocalRelayApp
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeAudio
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypePlainText

/** Relay on an iPhone, as the app's Swift part sees it. */
class PhoneRelay(output: () -> SoundOutput) {
    private val scope = MainScope()
    private val relay: LocalRelay = LocalRelay(
        PhoneDevice.relayFolder,
        PhoneDevice,
        scope,
        LocalPlayerEngine { PhoneAudio(output(), onRefused = ::soundRefused) },
    )
    private val files = FileChoice { screen }
    private val haptics = PhoneHaptics(scope) { resolveHaptic(it, null, relay.settings.hapticIntensity) }

    val screen: UIViewController by lazy {
        val host = LocalHost(
            features = setOf(HostFeature.EDIT_DETAILS, HostFeature.FIND_LYRICS, HostFeature.TRACKING, HostFeature.SHARE_MENU),
            onChooseMusic = ::addSongs,
            onImportLyrics = ::importLyrics,
            // The buttons on the side set the volume of everything, and Apple asks players to leave it at that.
            changesVolume = false,
            onSharePicture = { name, jpeg -> if (!screen.sharePicture(name, jpeg)) relay.messages.say("The picture couldn't be shared.") },
            onChoosePicture = { onChosen ->
                files.choose(listOf(UTTypeImage), several = false) { chosen ->
                    val picture = chosen.firstOrNull()?.let { runCatching { FileSystem.SYSTEM.source(it) }.getOrNull() }
                    if (picture == null) relay.messages.say("Relay couldn't read that picture. Try another one.") else onChosen(picture)
                }
            },
        )
        ComposeUIViewController {
            val controller = LocalUIViewController.current
            val lightText = RelayColors.Paper.luminance() > 0.5f
            // The clock and the battery take the colour that can be read on Relay's own background.
            LaunchedEffect(lightText) {
                controller.view.window?.overrideUserInterfaceStyle =
                    if (lightText) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight
            }
            CompositionLocalProvider(LocalRelayHaptics provides haptics) { LocalRelayApp(relay, host) }
        }
    }

    private var away = false

    init {
        relay.start()
        LockScreen(relay, scope).start()
    }

    /** Songs may have been put into the folder with the Files app or the Finder meanwhile. */
    fun cameToFront() {
        if (away) relay.readLibrary(restoreQueue = relay.settings.resumeQueue)
        away = false
    }

    fun wentToBack() {
        away = true
        relay.save()
    }

    private fun soundRefused() {
        scope.launch {
            relay.engine.pause()
            relay.messages.say("The iPhone doesn't let Relay play right now.")
        }
    }

    private fun addSongs() = files.choose(listOf(UTTypeAudio), several = true) { chosen ->
        scope.launch {
            val added = withContext(PhoneDevice.io) { PhoneDevice.files.moveInto(PhoneDevice.musicFolder, chosen) }
            relay.messages.say(if (added == 1) "Added 1 song." else "Added $added songs.")
            relay.readLibrary()
        }
    }

    private fun importLyrics() {
        val track = relay.engine.state.value.currentTrack ?: return
        files.choose(listOfNotNull(UTTypePlainText, UTType.typeWithFilenameExtension("lrc")), several = false) { chosen ->
            val text = chosen.firstOrNull()?.let(relay::readText)
            if (text == null) relay.messages.say("Relay couldn't read this file.") else relay.lyrics.save(track, text)
        }
    }
}
