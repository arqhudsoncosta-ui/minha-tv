package app.tiviate.core.match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchNameTest {
    private fun read(name: String) = MatchName.parse(name).let { Triple(it.home, it.away, it.minuteOfDay) }

    @Test
    fun sidesAndKickOffAreReadHoweverTheyAreWritten() {
        val wanted = Triple("Flamengo", "Palmeiras", 16 * 60)
        for (name in listOf(
            "16:00 Flamengo x Palmeiras", "16:00 | Flamengo x Palmeiras FHD", "BRASILEIRÃO: Flamengo X Palmeiras - 16h00", "Flamengo vs Palmeiras (Premiere) 16h",
            "28/12 16:00 - Flamengo x Palmeiras [HD]", "JOGO 01 - Flamengo x Palmeiras - 16:00", "⚽ 16h00 • Flamengo x Palmeiras 4K",
        )) assertEquals(name, wanted, read(name))
        assertEquals(Triple("Atlético-MG", "São Paulo", 21 * 60 + 30), read("Atlético-MG x São Paulo 21h30"))
    }

    @Test
    fun aNameWithoutAMatchKeepsItsTitle() {
        val e = MatchName.parse("20:00 - UFC 330 Card Principal | HD")
        assertNull(e.home)
        assertEquals("UFC 330 Card Principal", e.title)
        assertEquals(20 * 60, e.minuteOfDay)
        assertNull(MatchName.parse("Flamengo x Palmeiras").minuteOfDay)
    }

    @Test
    fun theGroupOfTheDaysGamesIsRecognised() {
        for (g in listOf("Jogos do Dia", "JOGOS DO DIA", "⚽ Jogos de Hoje", "Futebol ao Vivo")) assertTrue(g, MatchName.isGroup(g))
        for (g in listOf("Filmes", "Esportes", "Jogos Mortais", null)) assertFalse("$g", MatchName.isGroup(g))
    }
}
