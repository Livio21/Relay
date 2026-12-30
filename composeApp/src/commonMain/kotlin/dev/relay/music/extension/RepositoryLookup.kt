package dev.relay.music.extension

import okio.ByteString.Companion.decodeBase64

/** What came of looking up the address of a repository. Looking one up never trusts it. */
data class RepositoryLookup(
    /** What was typed, pasted or handed over by a link. */
    val address: String,
    val looking: Boolean = false,
    val repository: RepositoryDescriptor? = null,
    /** What it offers, from its signed list. Null when that list couldn't be read. */
    val extensions: List<ExtensionCatalogEntry>? = null,
    /** Why there is nothing to review, or why the list is missing. */
    val problem: String? = null,
)

/**
 * A short form of a repository's key that two people can compare by eye: the first eight bytes of
 * its SHA-256, in groups of four. Null when the key isn't Base64.
 */
fun RepositoryDescriptor.keyFingerprint(): String? =
    signingPublicKey.trim().decodeBase64()?.takeIf { it.size > 0 }?.sha256()?.hex()?.take(16)?.chunked(4)?.joinToString(" ")
