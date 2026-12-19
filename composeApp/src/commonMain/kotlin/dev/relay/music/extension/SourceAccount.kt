package dev.relay.music.extension

/** What a source detail screen needs to know about its host-managed browser account. */
enum class SourceAccountStatus { SIGNED_OUT, CONNECTED, ERROR }

data class SourceAccountUi(
    val providerName: String,
    val status: SourceAccountStatus,
    /** Only present for [SourceAccountStatus.ERROR]. */
    val message: String? = null,
)
