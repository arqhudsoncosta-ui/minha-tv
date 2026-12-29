package app.tiviate.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Each profile's picture, in the app's own files: a photo sent from the phone, or one of [EMOJI]. */
object Avatars {
    val EMOJI = listOf("🦊", "🐼", "🦁", "🐸", "🐙", "🦉", "🐯", "🐨", "🚀", "⚽", "🎮", "🎬")
    private const val SIDE = 384
    private const val MAX_SIDE = 4_096

    /** Goes up with every change, so what shows a picture looks again. */
    var version by mutableIntStateOf(0)
        private set

    private fun file(context: Context, id: Long, type: String) = File(File(context.filesDir, "avatars").apply { mkdirs() }, "$id.$type")

    fun photo(context: Context, id: Long): File? = file(context, id, "jpg").takeIf { it.exists() }
    fun emoji(context: Context, id: Long): String? = file(context, id, "txt").takeIf { it.exists() }?.readText()?.takeIf { it in EMOJI }

    fun setEmoji(context: Context, id: Long, emoji: String) {
        remove(context, id)
        file(context, id, "txt").writeText(emoji)
        version++
    }

    fun remove(context: Context, id: Long) {
        file(context, id, "jpg").delete()
        file(context, id, "txt").delete()
        version++
    }

    /** [data]: the phone page's "data:image/jpeg;base64,…". Kept as a small square of its middle; false when it isn't a picture. */
    suspend fun setPhoto(context: Context, id: Long, data: String): Boolean {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = Base64.decode(data.substringAfter("base64,"), Base64.DEFAULT)
                val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
                require(size.outWidth in 1..MAX_SIDE && size.outHeight in 1..MAX_SIDE)
                val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                val side = minOf(picture.width, picture.height)
                val from = Rect((picture.width - side) / 2, (picture.height - side) / 2, (picture.width + side) / 2, (picture.height + side) / 2)
                val square = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(square).drawBitmap(picture, from, Rect(0, 0, SIDE, SIDE), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                file(context, id, "jpg").outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                file(context, id, "txt").delete()
            }.isSuccess
        }
        if (ok) version++
        return ok
    }
}
