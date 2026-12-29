package app.tiviate.ui.stream

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.tiviate.data.db.ChannelEntity
import app.tiviate.data.db.MovieEntity
import app.tiviate.data.db.SeriesEntity
import app.tiviate.data.db.TitleName
import app.tiviate.data.db.VodDao
import app.tiviate.ui.LocalGraph
import app.tiviate.ui.LocalNavigator
import app.tiviate.ui.Screen
import app.tiviate.ui.components.TvTextField
import app.tiviate.ui.library.newEpisodesOf
import app.tiviate.ui.player.focusSoon
import app.tiviate.ui.t
import app.tiviate.ui.tf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val FOUND = 40

private class Found(val query: String, val films: List<MovieEntity>, val series: List<SeriesEntity>, val channels: List<ChannelEntity>)

/** Films, series and channels by name, as the viewer types; the guide's programmes are one card away. */
@Composable
internal fun SearchContent(pid: Long, livePid: Long, rowsFocus: FocusRequester) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val vod = graph.db.vod()
    var text by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<Found?>(null) }
    var busy by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    var rowsFocused by remember { mutableStateOf(false) }
    val art = remember { mutableStateMapOf<String, TitleArt>() }
    val newEpisodes by remember(pid) { newEpisodesOf(graph, pid) }.collectAsStateWithLifecycle(emptyList())
    LaunchedEffect(Unit) { focusSoon(field) }
    LaunchedEffect(text) {
        val q = text.trim()
        if (q.length < 2) { found = null; busy = false; return@LaunchedEffect }
        busy = true
        delay(350)
        found = Found(
            q, findMovies(vod, pid, q), findSeries(vod, pid, q),
            runCatching { graph.channels.searchChannels(livePid, q, true).take(FOUND) }.getOrDefault(emptyList()),
        )
        busy = false
    }
    Column(Modifier.fillMaxSize().padding(top = 70.dp)) {
        Column(Modifier.fillMaxWidth(0.72f).padding(start = STREAM_START, bottom = 14.dp)) {
            TvTextField(
                "", text, { text = it }, Modifier.focusRequester(field), tag = "stream_search_field", hint = t("Movie, series or channel"), keyboardType = KeyboardType.Text,
                onSearch = { runCatching { rowsFocus.requestFocus() } }, pill = true, leadingIcon = Icons.Rounded.Search, busy = busy,
            )
        }
        StreamRows(Modifier.weight(1f).onFocusChanged { rowsFocused = it.hasFocus }, rowsFocus) { rows ->
            val f = found
            fun titles(key: String, name: String, items: List<Any>) {
                if (items.isNotEmpty()) rows.row(key) {
                    TitleCards(name, key, items, art, newEpisodes, false, {}, { loadArt(graph, pid, it, withDetails = false, art) }, { openTitle(nav, pid, it) }, null)
                }
            }
            if (f != null) {
                titles("films", t("Movies"), f.films)
                titles("series", t("Series"), f.series)
                if (f.channels.isNotEmpty()) rows.row("channels") {
                    CardRow(t("Channels"), "channels") {
                        itemsIndexed(f.channels, key = { _, c -> c.id }) { i, c ->
                            TvCard(c.name, "stream_found_channel_$i", i == 0, {}, { scope.launch { playChannel(graph, nav, c) } }) { ChannelPicture(c) }
                        }
                    }
                }
                if (f.films.isEmpty() && f.series.isEmpty() && f.channels.isEmpty()) rows.row("none") { Note(tf("Nothing found for “%s”.", f.query)) }
            }
            rows.row("guide") {
                CardRow(t("On TV"), "guide") {
                    item {
                        TvCard(t("Search the TV guide"), "stream_search_guide", true, {}, { nav.push(Screen.Search) }) {
                            Text(t("Programmes"), Modifier.align(Alignment.Center), style = TextStyle(color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
                        }
                    }
                }
            }
        }
    }
}


private val MARKS = Regex("\\p{Mn}+")
internal fun plain(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(MARKS, "").lowercase()

/** [q] with "_", any one letter to SQLite, where a name could have an accent. */
internal fun openLetters(q: String): String = plain(q).map { if (it in "aeioucn") '_' else it }.joinToString("")

/** Of [names], those that have [q], accents or not; the ones that begin with it first. */
internal suspend fun pickTitles(names: List<TitleName>, q: String): List<Long> = withContext(Dispatchers.Default) {
    val wanted = plain(q)
    names.map { it.id to plain(it.name) }.filter { wanted in it.second }.sortedBy { !it.second.startsWith(wanted) }.take(FOUND).map { it.first }
}

internal suspend fun findMovies(vod: VodDao, pid: Long, q: String): List<MovieEntity> {
    val ids = pickTitles(vod.movieNamesLike(pid, openLetters(q)), q)
    return vod.movieByIds(pid, ids).sortedBy { ids.indexOf(it.streamId) }
}

internal suspend fun findSeries(vod: VodDao, pid: Long, q: String): List<SeriesEntity> {
    val ids = pickTitles(vod.seriesNamesLike(pid, openLetters(q)), q)
    return vod.seriesByIds(pid, ids).sortedBy { ids.indexOf(it.seriesId) }
}
