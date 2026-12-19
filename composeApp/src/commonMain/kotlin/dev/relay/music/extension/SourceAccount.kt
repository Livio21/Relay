package dev.relay.music.extension

/** What a source detail screen needs to know about its host-managed browser account. */
enum class SourceAccountStatus { SIGNED_OUT, PENDING, CONNECTED, ERROR }

data class SourceAccountUi(
    val providerName: String,
    val status: SourceAccountStatus,
    /** Waiting instruction for [SourceAccountStatus.PENDING], or the error detail for ERROR. */
    val message: String? = null,
)
