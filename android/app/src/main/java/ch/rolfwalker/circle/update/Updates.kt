package ch.rolfwalker.circle.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import ch.rolfwalker.circle.BuildConfig
import ch.rolfwalker.circle.core.Release
import ch.rolfwalker.circle.core.parseRelease
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Updates straight from the releases on GitHub. Android only installs them if they carry the same signature. */
object Updates {
    private const val LATEST = "https://api.github.com/repos/rolfwalker71-commits/Circles/releases/latest"
    private val client = OkHttpClient()

    /** The newest release if it is newer than this app, otherwise null. Throws without a connection. */
    suspend fun newer(): Release? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub antwortet mit ${response.code}")
            parseRelease(response.body.string())?.takeIf { it.code > BuildConfig.VERSION_CODE }
        }
    }

    /** Loads the APK into the cache; [progress] counts from 0 to 1. */
    suspend fun download(context: Context, release: Release, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "updates").apply { mkdirs() }
        folder.listFiles()?.forEach { it.delete() }
        val file = File(folder, "circle-${release.code}.apk")
        client.newCall(Request.Builder().url(release.url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Laden fehlgeschlagen (${response.code})")
            response.body.byteStream().use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (release.size > 0) progress((done.toFloat() / release.size).coerceAtMost(1f))
                    }
                    if (release.size > 0 && done != release.size) throw IOException("Die Datei kam unvollständig an")
                }
            }
        }
        // Not somebody else's app, and not an older Circle.
        val info = context.packageManager.getPackageArchiveInfo(file.path, 0)
        if (info?.packageName != context.packageName || info.longVersionCode <= BuildConfig.VERSION_CODE) {
            file.delete()
            throw IOException("Die geladene Datei ist keine neuere Circle-App")
        }
        file
    }

    fun mayInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    /** The Android page on which this app is allowed to install updates. */
    fun allowInstall(context: Context) = context.startActivity(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
    )

    /** Hands the file to Android, which asks the person before installing. */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
