package ch.rolfwalker.circle.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A published version of the phone app. */
data class Release(val name: String, val code: Long, val url: String, val size: Long)

@Serializable
private data class GithubAsset(val name: String, val browser_download_url: String, val size: Long = 0)

@Serializable
private data class GithubRelease(val assets: List<GithubAsset> = emptyList())

private val lenient = Json { ignoreUnknownKeys = true }

/** The phone APK is called circle-<version>-<build>.apk; the watch APK next to it does not match. */
private val phoneApk = Regex("""circle-([0-9.]+)-(\d+)\.apk""")

/** Reads GitHub's description of a release; null if it carries no phone app. */
fun parseRelease(json: String): Release? = lenient.decodeFromString<GithubRelease>(json).assets.firstNotNullOfOrNull { asset ->
    val match = phoneApk.matchEntire(asset.name) ?: return@firstNotNullOfOrNull null
    if (!asset.browser_download_url.startsWith("https://github.com/")) return@firstNotNullOfOrNull null
    val code = match.groupValues[2].toLongOrNull() ?: return@firstNotNullOfOrNull null
    Release(match.groupValues[1], code, asset.browser_download_url, asset.size)
}
