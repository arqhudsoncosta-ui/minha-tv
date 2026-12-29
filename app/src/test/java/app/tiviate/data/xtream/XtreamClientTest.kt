package app.tiviate.data.xtream

import app.tiviate.core.xtream.XtreamCredentials
import app.tiviate.core.xtream.XtreamMovie
import app.tiviate.data.sync.SyncException
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class XtreamClientTest {
    private val server = MockWebServer()
    private val client = XtreamClient(OkHttpClient())
    private lateinit var login: XtreamCredentials

    @Before
    fun setUp() {
        server.start()
        login = XtreamCredentials(server.url("/").toString().trimEnd('/'), "ana maria", "p&s=1")
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun theLoginIsEncodedAndTheActionSent() {
        server.enqueue(MockResponse().setBody("""[{"category_id":2,"category_name":"Drama"}]"""))
        assertEquals("Drama", client.movieCategories(login, "Box/1").single().name)
        val asked = server.takeRequest()
        assertEquals("/player_api.php", asked.requestUrl!!.encodedPath)
        assertEquals("ana maria", asked.requestUrl!!.queryParameter("username"))
        assertEquals("p&s=1", asked.requestUrl!!.queryParameter("password"))
        assertEquals("get_vod_categories", asked.requestUrl!!.queryParameter("action"))
        assertEquals("Box/1", asked.getHeader("User-Agent"))
    }

    @Test
    fun filmsArriveOneByOne() {
        server.enqueue(MockResponse().setBody("""[{"stream_id":"7","name":"Um","container_extension":"mp4"},{"stream_id":8,"name":"Dois"}]"""))
        val films = ArrayList<XtreamMovie>()
        assertEquals(2, client.movies(login, null) { films += it })
        assertEquals(listOf(7L, 8L), films.map { it.streamId })
    }

    @Test
    fun aFailureNeverShowsTheLogin() {
        server.enqueue(MockResponse().setResponseCode(403))
        val e = runCatching { client.account(login, null) }.exceptionOrNull()
        assertTrue(e is SyncException)
        assertEquals("Account download failed: HTTP 403", e!!.message)
        assertFalse(e.message!!.contains("p&s=1"))
    }
}
