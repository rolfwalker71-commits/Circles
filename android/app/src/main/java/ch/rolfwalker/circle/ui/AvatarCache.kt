package ch.rolfwalker.circle.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.Member
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Own photos of the members. The server marks one by an avatar value like "c1766000000000" that changes with
 * each new photo; the file is kept under this value, so the lists, the map, widgets and notices read it
 * without waiting for the network.
 */
object AvatarCache {
    private const val SIZE = 256

    fun isPhoto(avatar: String?): Boolean = avatar != null && avatar.startsWith("c")

    private fun folder(context: Context) = File(context.filesDir, "avatars")

    private fun file(context: Context, memberId: Int, avatar: String) = File(folder(context), "$memberId-$avatar.jpg")

    private val decoded = HashMap<String, Bitmap>()

    /** The photo if it has been downloaded; null for bundled pictures, initials and photos not yet loaded. */
    @Synchronized
    fun bitmap(context: Context, memberId: Int, avatar: String?): Bitmap? {
        if (!isPhoto(avatar)) return null
        val file = file(context, memberId, avatar!!)
        decoded[file.name]?.let { return it }
        if (!file.exists()) return null
        val bitmap = BitmapFactory.decodeFile(file.path) ?: return null
        decoded[file.name] = bitmap
        return bitmap
    }

    fun bitmap(context: Context, member: Member): Bitmap? = bitmap(context, member.id, member.avatar)

    /** Downloads missing photos and removes old ones. Failures keep the initials for now. */
    suspend fun sync(context: Context, account: Account, members: List<Member>) = withContext(Dispatchers.IO) {
        val wanted = members.filter { isPhoto(it.avatar) }.associate { "${it.id}-${it.avatar}.jpg" to it }
        val dir = folder(context)
        dir.mkdirs()
        dir.listFiles()?.filter { it.name !in wanted }?.forEach {
            it.delete()
            synchronized(this@AvatarCache) { decoded.remove(it.name) }
        }
        for ((name, member) in wanted) {
            val target = File(dir, name)
            if (target.exists()) continue
            runCatching {
                val bytes = Api.avatarImage(account, member.id)
                val temporary = File(dir, "$name.part")
                temporary.writeBytes(bytes)
                temporary.renameTo(target)
            }
        }
    }

    /** Scales a picked picture to a centred square and compresses it, which keeps the upload small. */
    suspend fun prepare(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
        val source = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw java.io.IOException("Das Bild lässt sich nicht lesen")
        val side = minOf(source.width, source.height)
        val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
        out.toByteArray()
    }
}
