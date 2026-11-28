package com.tinaut1986.porkilo.update

enum class UpdateChannel { STABLE, BETA }

data class ReleaseInfo(
    val tag: String,
    val isPrerelease: Boolean,
    val isDraft: Boolean,
    val apkUrl: String?,
    val apkSize: Long,
    val body: String
) {
    val version: String get() = tag.removePrefix("v")
}

object UpdateLogic {

    private data class ParsedVersion(val numbers: List<Int>, val isPreRelease: Boolean)

    // "v1.3.1" -> [1, 3, 1]; "1.3.1-dev.4+abc" -> [1, 3, 1] marked as pre-release,
    // because a dev build of X.Y.Z always precedes the tag X.Y.Z.
    private fun parse(version: String): ParsedVersion {
        val clean = version.trim().removePrefix("v")
        val core = clean.substringBefore('-').substringBefore('+')
        val numbers = core.split('.').map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        return ParsedVersion(numbers, clean.length != core.length)
    }

    fun compareVersions(a: String, b: String): Int {
        val pa = parse(a)
        val pb = parse(b)
        for (i in 0 until maxOf(pa.numbers.size, pb.numbers.size)) {
            val diff = pa.numbers.getOrElse(i) { 0 }.compareTo(pb.numbers.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return when {
            pa.isPreRelease == pb.isPreRelease -> 0
            pa.isPreRelease -> -1
            else -> 1
        }
    }

    /** Newest installable release for the channel, or null when nothing is newer than [installedVersion]. */
    fun selectUpdate(
        releases: List<ReleaseInfo>,
        channel: UpdateChannel,
        installedVersion: String
    ): ReleaseInfo? = releases
        .filter { !it.isDraft && it.apkUrl != null }
        .filter { channel == UpdateChannel.BETA || !it.isPrerelease }
        .maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
        ?.takeIf { compareVersions(it.version, installedVersion) > 0 }

    /** Bullet lines of the "## Changelog" section that the release workflow writes. */
    fun changelogLines(body: String, limit: Int = 8): List<String> = body
        .lineSequence()
        .dropWhile { !it.trim().equals("## Changelog", ignoreCase = true) }
        .drop(1)
        .map { it.trim() }
        .takeWhile { !it.startsWith("#") }
        .filter { it.startsWith("- ") }
        .map { it.removePrefix("- ").replace(Regex("""\s*\([0-9a-f]{7,}\)$"""), "") }
        .take(limit)
        .toList()
}
