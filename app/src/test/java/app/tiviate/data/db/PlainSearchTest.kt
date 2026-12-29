package app.tiviate.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tiviate.ui.stream.openLetters
import app.tiviate.ui.stream.plain
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlainSearchTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TiviateDatabase::class.java).allowMainThreadQueries().build()

    @After
    fun close() = db.close()

    private fun find(q: String) = runBlocking { db.vod().findMoviesPlain(1, openLetters(q), plain(q), 40).map { it.name } }

    @Test
    fun accentsDontMatterEitherWay() {
        val names = listOf("A Família Addams", "Familia do Bagulho", "Coração Valente", "Farmácia", "CORAÇÃO", "Up", "Ação")
        db.vod().upsertMoviesBlocking(names.mapIndexed { i, n -> MovieEntity(1, i.toLong(), n, null, null, null, "mp4", null, i, 1) })
        assertEquals("titles that begin with it first", listOf("Familia do Bagulho", "A Família Addams"), find("familia"))
        assertEquals(listOf("Familia do Bagulho", "A Família Addams"), find("Família"))
        assertEquals(listOf("Coração Valente", "CORAÇÃO"), find("coracao"))
        assertEquals(listOf("Ação"), find("acao").take(1))
        assertEquals(listOf("Up"), find("up"))
        assertEquals(emptyList<String>(), find("xyz"))
    }

    /** History: films, and each series once by its latest episode, finished or not. */
    @Test
    fun historyHasEachTitleOnce() = runBlocking {
        fun seen(key: String, at: Long, series: Long? = null, done: Boolean = false) = WatchProgressEntity(1, key, key, null, 5, 10, at, series, done)
        for (p in listOf(seen("movie:1", 10, done = true), seen("episode:5", 20, 9), seen("episode:6", 30, 9), seen("recording:3", 40))) db.vod().saveProgress(p)
        assertEquals(listOf("episode:6", "movie:1"), db.vod().history(1, 60).first().map { it.itemKey })
    }
}
