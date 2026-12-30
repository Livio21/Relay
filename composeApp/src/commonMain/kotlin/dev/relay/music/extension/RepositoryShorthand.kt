package dev.relay.music.extension

private val GITHUB_SHORTHAND = Regex("^([A-Za-z0-9._-]+)/([A-Za-z0-9._-]+)$")
private val GITHUB_URL =
    Regex("^(?:https://)?(?:www\\.)?github\\.com/([A-Za-z0-9._-]+)/([A-Za-z0-9._-]+?)(?:\\.git)?(?:/(?:tree|blob)/([A-Za-z0-9._-]+)(?:/repository\\.json)?)?/?$")

/** The branches a repository on GitHub usually keeps its files on, the likelier one first. */
private val USUAL_BRANCHES = listOf("main", "master")

private const val DESCRIPTOR = "repository.json"

/**
 * Turns what a user is likely to have on hand into the addresses Relay should read, in the order
 * to try them: `owner/repo`, a GitHub page, a site that keeps a repository.json, or the address of
 * the file itself. Empty when the input is none of these. Nothing found this way is trusted: the
 * repository and its key are shown for review first.
 */
fun repositoryDescriptorUrls(input: String): List<String> {
    val value = input.trim()
    val github = GITHUB_URL.matchEntire(value) ?: GITHUB_SHORTHAND.matchEntire(value)
    if (github != null) {
        val (owner, repository) = github.groupValues.drop(1)
        val branch = github.groupValues.getOrNull(3).orEmpty()
        return (if (branch.isEmpty()) USUAL_BRANCHES else listOf(branch))
            .map { "https://raw.githubusercontent.com/$owner/$repository/$it/$DESCRIPTOR" }
    }
    if (!value.startsWith("https://") || value.any(Char::isWhitespace) || value.length <= "https://".length) return emptyList()
    val path = value.substringBefore('?').substringBefore('#')
    return if (path.endsWith(".json") || path != value) listOf(value) else listOf(value, "${value.trimEnd('/')}/$DESCRIPTOR")
}

/** The first address [repositoryDescriptorUrls] would read, or null when the input is no address. */
fun repositoryDescriptorUrl(input: String): String? = repositoryDescriptorUrls(input).firstOrNull()
