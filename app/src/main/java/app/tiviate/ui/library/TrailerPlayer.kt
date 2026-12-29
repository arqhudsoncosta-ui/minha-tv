package app.tiviate.ui.library

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.tiviate.ui.player.focusSoon

/**
 * The trailer over the whole screen, in YouTube's own embedded player. OK pauses, Left and Right skip 10 seconds, Back
 * closes. [onFailed]: the video's owner doesn't allow it outside YouTube, or this device has no web view.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrailerPlayer(videoId: String, onFailed: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val web = remember(videoId) {
        runCatching {
            WebView(context).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                // The remote's keys stay with this screen: inside the page they would move between YouTube's links.
                isFocusable = false
                settings.javaScriptEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                webChromeClient = WebChromeClient()
                addJavascriptInterface(TrailerEvents(onFailed, onClose), "app")
                // YouTube asks embedders to say who they are: the page's address is the app's.
                loadDataWithBaseURL("https://${context.packageName}", page(videoId), "text/html", "utf-8", null)
            }
        }.getOrNull()
    }
    if (web == null) { LaunchedEffect(Unit) { onFailed() }; return }
    DisposableEffect(web) { onDispose { web.loadUrl("about:blank"); web.destroy() } }
    val focus = remember { FocusRequester() }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(Unit) { focusSoon(focus) }
        Box(
            Modifier.fillMaxSize().background(Color.Black).testTag("trailer_player").focusRequester(focus)
                .onPreviewKeyEvent { e ->
                    val js = when (e.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.Spacebar -> "toggle()"
                        Key.DirectionLeft, Key.MediaRewind -> "skip(-10)"
                        Key.DirectionRight, Key.MediaFastForward -> "skip(10)"
                        else -> return@onPreviewKeyEvent false
                    }
                    if (e.type == KeyEventType.KeyDown) web.evaluateJavascript(js, null)
                    true
                }
                .focusable(),
        ) { AndroidView({ web }, Modifier.fillMaxSize()) }
    }
}

/** Called by the page, on a thread of the web view's own. */
private class TrailerEvents(private val failed: () -> Unit, private val ended: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    @JavascriptInterface fun failed() { main.post(failed) }
    @JavascriptInterface fun ended() { main.post(ended) }
}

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
