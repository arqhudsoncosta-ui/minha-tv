package app.tiviate.ui.library

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.TextView
import app.tiviate.ui.t

/**
 * A trailer over the whole screen, in YouTube's own embedded player. OK pauses, Left and Right skip 10 seconds, Up opens
 * it in YouTube, Back closes. A window of its own with nothing around the web view: in a dialog over the app a TV played
 * the sound without the picture. When the video's owner allows it only on YouTube, YouTube opens.
 */
class TrailerActivity : Activity() {
    private var web: WebView? = null
    private var left = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = Trailer.youTubeId(intent.getStringExtra(EXTRA_VIDEO)) ?: return finish()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        // No web view on this device: YouTube.
        val view = runCatching { WebView(this) }.getOrNull() ?: return openYouTube()
        web = view
        // The remote's keys stay with this screen: inside the page they would move between YouTube's links.
        view.isFocusable = false
        // Drawn as one picture with the page. Otherwise the video goes on a plane behind the window, which some TVs never show.
        view.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        view.settings.javaScriptEnabled = true
        view.settings.mediaPlaybackRequiresUserGesture = false
        view.webChromeClient = WebChromeClient()
        view.addJavascriptInterface(Events(), "app")
        val hint = TextView(this).apply {
            text = t("No picture? Press Up to watch it in YouTube")
            setTextColor(Color.WHITE)
            textSize = 14f
            setBackgroundColor(0x99000000.toInt())
            val pad = (10 * resources.displayMetrics.density).toInt()
            setPadding(pad * 2, pad, pad * 2, pad)
        }
        setContentView(
            FrameLayout(this).apply {
                addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                addView(hint, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = 40 })
            },
        )
        hint.postDelayed({ hint.visibility = View.GONE }, 8_000)
        // YouTube asks embedders to say who they are: the page's address is the app's.
        view.loadDataWithBaseURL("https://$packageName", page(id), "text/html", "utf-8", null)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val js = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> "toggle()"
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> "skip(-10)"
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "skip(10)"
            KeyEvent.KEYCODE_DPAD_UP -> { if (event.action == KeyEvent.ACTION_DOWN) openYouTube(); return true }
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN) web?.evaluateJavascript(js, null)
        return true
    }

    private fun openYouTube() {
        if (left) return
        left = true
        Trailer.open(this, intent.getStringExtra(EXTRA_VIDEO), intent.getStringExtra(EXTRA_TITLE).orEmpty())
        finish()
    }

    override fun onPause() { super.onPause(); web?.onPause() }
    override fun onResume() { super.onResume(); web?.onResume() }
    override fun onDestroy() {
        web?.let { (it.parent as? android.view.ViewGroup)?.removeView(it); it.destroy() }
        web = null
        super.onDestroy()
    }

    /** Called by the page, on a thread of the web view's own. */
    private inner class Events {
        @JavascriptInterface fun failed() { runOnUiThread { if (!isFinishing) openYouTube() } }
        @JavascriptInterface fun ended() { runOnUiThread { finish() } }
    }

    companion object {
        const val EXTRA_VIDEO = "video"
        const val EXTRA_TITLE = "title"

        /** [videoId] is checked by [Trailer.youTubeId]: letters, digits, "-" and "_" only. */
        private fun page(videoId: String) = """
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#p{margin:0;width:100%;height:100%;background:#000;overflow:hidden}</style></head><body><div id="p"></div><script>
var player, ready = false;
function onYouTubeIframeAPIReady() {
  player = new YT.Player('p', { width: '100%', height: '100%', videoId: '$videoId',
    playerVars: { autoplay: 1, playsinline: 1, rel: 0, controls: 1, fs: 0 },
    events: {
      onReady: function (e) { ready = true; e.target.playVideo(); },
      onError: function () { app.failed(); },
      onStateChange: function (e) { if (e.data === 0) app.ended(); }
    } });
}
function toggle() { if (ready) { if (player.getPlayerState() === 1) player.pauseVideo(); else player.playVideo(); } }
function skip(s) { if (ready) player.seekTo(Math.max(0, player.getCurrentTime() + s), true); }
setTimeout(function () { if (!ready) app.failed(); }, 15000);
</script><script src="https://www.youtube.com/iframe_api" onerror="app.failed()"></script></body></html>
""".trimIndent()
    }
}
