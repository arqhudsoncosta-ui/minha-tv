package app.tiviate.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import app.tiviate.ui.t

/** A film's or series' trailer: the provider's YouTube video, or a YouTube search when it has none that works. */
object Trailer {
    private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")

    private val YOUTUBE_LINK = Regex("""(?:youtu\.be/|youtube(?:-nocookie)?\.com/(?:watch\?(?:[^#]*&)?v=|embed/|shorts/|live/))([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""")

    /** The video of [trailer] (an id or a YouTube link), for the player inside the app; null: something else. */
    fun youTubeId(trailer: String?): String? {
        val t = trailer?.trim().orEmpty()
        return if (YOUTUBE_ID.matches(t)) t else YOUTUBE_LINK.find(t)?.groupValues?.get(1)
    }

    fun uri(trailer: String?, title: String): String {
        val t = trailer?.trim().orEmpty()
        return when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            YOUTUBE_ID.matches(t) -> "https://www.youtube.com/watch?v=$t"
            else -> "https://www.youtube.com/results?search_query=" + java.net.URLEncoder.encode("$title trailer", "UTF-8")
        }
    }

    /** Plays a YouTube video inside the app ([TrailerActivity]); anything else opens where it can. */
    fun play(context: Context, trailer: String?, title: String) {
        val id = youTubeId(trailer) ?: return open(context, trailer, title)
        runCatching {
            context.startActivity(Intent(context, TrailerActivity::class.java).putExtra(TrailerActivity.EXTRA_VIDEO, id).putExtra(TrailerActivity.EXTRA_TITLE, title))
        }.onFailure { open(context, trailer, title) }
    }

    /** Opens it in the YouTube app (or a browser); says so when the device has neither. */
    fun open(context: Context, trailer: String?, title: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri(trailer, title))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Toast.makeText(context, t("No app on this device can play the trailer."), Toast.LENGTH_LONG).show() }
    }
}
