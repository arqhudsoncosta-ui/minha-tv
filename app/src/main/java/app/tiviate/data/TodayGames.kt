package app.tiviate.data

import app.tiviate.core.match.GameMatcher
import app.tiviate.core.match.MatchName
import app.tiviate.core.sports.Game
import app.tiviate.core.sports.GameState
import app.tiviate.data.db.ChannelEntity
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** A game of the playlist's "Jogos do Dia" group: its channels (one per copy) and, when ESPN has it, the game itself. */
data class TodayGame(val key: String, val home: String?, val away: String?, val title: String, val startMs: Long?, val game: Game?, val channels: List<ChannelEntity>) {
    /** ESPN's word on it; without one, the clock's: a game counts as on for two hours and a half. */
    fun state(now: Long): GameState = game?.state ?: when {
        startMs == null || now < startMs -> GameState.PRE
        now - startMs < 150 * 60_000L -> GameState.LIVE
        else -> GameState.POST
    }
}

/** The day's games as the provider lists them, dressed with ESPN's badges, times and scores. */
class TodayGames(private val channels: ChannelRepository, private val scores: SportsScores) {
    suspend fun load(playlistId: Long, now: Long = System.currentTimeMillis()): List<TodayGame> = withContext(Dispatchers.Default) {
        val rows = channels.groups(playlistId).first().mapNotNull { it.name }.filter(MatchName::isGroup)
            .flatMap { channels.list(playlistId, Category.Group(it)) }
        if (rows.isEmpty()) return@withContext emptyList()
        merge(rows, scores.footballToday(), now)
    }

    companion object {
        fun merge(rows: List<ChannelEntity>, games: List<Game>, now: Long): List<TodayGame> {
            val midnight = Calendar.getInstance().run {
                timeInMillis = now
                for (f in listOf(Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND)) set(f, 0)
                timeInMillis
            }
            val found = LinkedHashMap<String, TodayGame>()
            for (c in rows) {
                val name = c.originalName ?: c.name
                val read = MatchName.parse(name)
                val start = read.minuteOfDay?.let { midnight + it * 60_000L }
                // The same sides can meet twice (men and women, or listed for tomorrow too): the one nearest the written time.
                val game = if (read.home == null) null else games.filter { GameMatcher.channelNamesGame(it, name) }
                    .minByOrNull { g -> start?.let { kotlin.math.abs(g.startMs - it) } ?: 0L }
                val key = game?.id ?: "${read.title.lowercase()}|${read.minuteOfDay}"
                val known = found[key]
                found[key] = known?.copy(channels = known.channels + c) ?: TodayGame(
                    key, game?.home?.short ?: read.home, game?.away?.short ?: read.away,
                    game?.let { g -> listOfNotNull(g.home?.name, g.away?.name).joinToString(" x ") } ?: read.title,
                    game?.takeIf { it.timeValid }?.startMs ?: start, game, listOf(c),
                )
            }
            return found.values.sortedBy { it.startMs ?: Long.MAX_VALUE }
        }
    }
}
