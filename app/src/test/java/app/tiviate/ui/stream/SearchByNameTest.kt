package app.tiviate.ui.stream

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchByNameTest {
    private val names = listOf("A Família Addams", "Familia do Bagulho", "Coração Valente", "Farmacia", "Up")

    /** As SQLite's LIKE: "_" is any one letter, capitals don't matter, accents do. */
    private suspend fun like(q: String, limit: Int): List<String> {
        val pattern = Regex(q.map { if (it == '_') "." else Regex.escape(it.toString()) }.joinToString(""), RegexOption.IGNORE_CASE)
        return names.filter { pattern.containsMatchIn(it) }.take(limit)
    }

    private fun find(q: String) = runBlocking { byName(q, { it }, ::like) }

    @Test
    fun accentsDontMatterEitherWay() {
        assertEquals(setOf("A Família Addams", "Familia do Bagulho"), find("familia").toSet())
        assertEquals(setOf("A Família Addams", "Familia do Bagulho"), find("família").toSet())
        assertEquals(listOf("Coração Valente"), find("coracao"))
        assertEquals(listOf("Up"), find("up"))
    }
}
