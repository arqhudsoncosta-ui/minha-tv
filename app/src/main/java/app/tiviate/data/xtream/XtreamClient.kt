package app.tiviate.data.xtream

import app.tiviate.core.xtream.XtreamAccount
import app.tiviate.core.xtream.XtreamCategory
import app.tiviate.core.xtream.XtreamCredentials
import app.tiviate.core.xtream.XtreamJson
import app.tiviate.core.xtream.XtreamLiveStream
import app.tiviate.core.xtream.XtreamMovie
import app.tiviate.core.xtream.XtreamSeries
import app.tiviate.core.xtream.XtreamVodJson
import app.tiviate.data.sync.SyncException
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import retrofit2.http.Streaming
import retrofit2.http.Url

/**
 * The Xtream Codes API: every call is `player_api.php` with a different `action`. The address is a [Url] because each
 * playlist has its own server. [Streaming]: a list can hold 100,000 titles, and Retrofit would otherwise keep it whole in memory.
 */
interface XtreamService {
    @Streaming
    @GET
    fun call(
        @Url url: String,
        @Header("User-Agent") userAgent: String?,
        @Query("username") username: String,
        @Query("password") password: String,
        @Query("action") action: String?,
        @Query("vod_id") vodId: Long?,
        @Query("series_id") seriesId: Long?,
    ): Call<ResponseBody>
}

/**
 * Typed Xtream calls. Retrofit makes the request; the answer is read by the streaming parsers of `:core`, which accept what
 * panels really send (numbers as text, lists as objects, broken items). Blocking: call it from Dispatchers.IO.
 * Every failure is a [SyncException] whose message never holds the login.
 */
class XtreamClient(http: OkHttpClient) {
    private val service = Retrofit.Builder()
        .baseUrl("http://localhost/") // never used: every call has its own address
        .callFactory(http)
        .build()
        .create(XtreamService::class.java)

    fun account(c: XtreamCredentials, userAgent: String?): XtreamAccount =
        open(c, userAgent, null, "Account").use { XtreamJson.account(it.source()) }

    fun liveCategories(c: XtreamCredentials, userAgent: String?): List<XtreamCategory> = categories(c, userAgent, "get_live_categories", "Categories")
    fun movieCategories(c: XtreamCredentials, userAgent: String?): List<XtreamCategory> = categories(c, userAgent, "get_vod_categories", "Movie groups")
    fun seriesCategories(c: XtreamCredentials, userAgent: String?): List<XtreamCategory> = categories(c, userAgent, "get_series_categories", "Series groups")

    /** Each list goes item by item to its callback; returns how many there were. */
    fun liveStreams(c: XtreamCredentials, userAgent: String?, onStream: (XtreamLiveStream) -> Unit): Int =
        open(c, userAgent, "get_live_streams", "Channels").use { XtreamJson.liveStreams(it.source(), onStream) }

    fun movies(c: XtreamCredentials, userAgent: String?, onMovie: (XtreamMovie) -> Unit): Int =
        open(c, userAgent, "get_vod_streams", "Movies").use { XtreamVodJson.movies(it.source(), onMovie) }

    fun series(c: XtreamCredentials, userAgent: String?, onSeries: (XtreamSeries) -> Unit): Int =
        open(c, userAgent, "get_series", "Series").use { XtreamVodJson.series(it.source(), onSeries) }

    /** The raw answer, which the library keeps in its cache (read with [XtreamVodJson.movieDetails]). Close it. */
    fun movieInfo(c: XtreamCredentials, userAgent: String?, streamId: Long): ResponseBody =
        open(c, userAgent, "get_vod_info", "Film", vodId = streamId)

    /** The raw answer: details, seasons and episodes (read with [XtreamVodJson.seriesInfo]). Close it. */
    fun seriesInfo(c: XtreamCredentials, userAgent: String?, seriesId: Long): ResponseBody =
        open(c, userAgent, "get_series_info", "Series", seriesId = seriesId)

    private fun categories(c: XtreamCredentials, userAgent: String?, action: String, what: String) =
        open(c, userAgent, action, what).use { XtreamJson.categories(it.source()) }

    private fun open(
        c: XtreamCredentials, userAgent: String?, action: String?, what: String, vodId: Long? = null, seriesId: Long? = null,
    ): ResponseBody {
        val response = try {
            service.call("${c.server}/player_api.php", userAgent?.takeIf { it.isNotBlank() }, c.username, c.password, action, vodId, seriesId).execute()
        } catch (e: IOException) {
            throw SyncException("$what download failed: ${e.message ?: e.javaClass.simpleName}", e)
        }
        if (!response.isSuccessful) throw SyncException("$what download failed: HTTP ${response.code()}")
        return response.body() ?: throw SyncException("$what download failed: empty answer")
    }
}
