package app.tiviate.ui.stream

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.tiviate.AppGraph
import app.tiviate.core.sports.GameState
import app.tiviate.data.Category
import app.tiviate.data.LibraryRepository
import app.tiviate.data.Resume
import app.tiviate.data.TodayGame
import app.tiviate.data.db.ChannelEntity
import app.tiviate.data.db.MovieEntity
import app.tiviate.data.db.SeriesEntity
import app.tiviate.ui.LocalGraph
import app.tiviate.ui.LocalNavigator
import app.tiviate.ui.Navigator
import app.tiviate.ui.Screen
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.components.RemoteImage
import app.tiviate.ui.library.newEpisodesOf
import app.tiviate.ui.player.Choice
import app.tiviate.ui.player.ChoiceDialog
import app.tiviate.ui.player.focusSoon
import app.tiviate.ui.t
import app.tiviate.ui.tf
import app.tiviate.ui.theme.Tokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val LIVE_RED = Color(0xFFE5273C)

/** Plays [channel] fullscreen; Back returns to the tab it was picked on. */
private suspend fun playChannel(graph: AppGraph, nav: Navigator, channel: ChannelEntity) {
    val playlist = graph.playlists.get(channel.playlistId) ?: return
    StreamNav.fromLive = true
    graph.player.tune(channel, playlist.userAgent)
    nav.replaceAll(Screen.Player)
}

private fun clockTime(ms: Long) = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

@Composable
private fun Note(text: String) = Text(
    text, Modifier.fillMaxWidth(0.7f).padding(start = STREAM_START, top = 12.dp).testTag("stream_note"),
    style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Medium),
)

// --- Games

/** The playlist's "Jogos do Dia": what is on, what comes later and what has ended, with badges, times and scores. */
@Composable
internal fun GamesContent(pid: Long, rowsFocus: FocusRequester, onFocus: (Boolean) -> Unit, onReady: () -> Unit) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    // Looked at again every minute while it is open: scores move, and games go from later to on now.
    val games by produceState<List<TodayGame>?>(null, pid) {
        while (true) { value = runCatching { graph.todayGames.load(pid) }.getOrNull() ?: value ?: emptyList(); delay(60_000) }
    }
    LaunchedEffect(games != null) { if (games != null) onReady() }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    var choosing by remember { mutableStateOf<TodayGame?>(null) }
    var chose by remember { mutableStateOf(false) }
    LaunchedEffect(choosing) { if (choosing == null && chose) focusSoon(rowsFocus) }
    val all = games.orEmpty()
    val now = System.currentTimeMillis()
    val focused = all.firstOrNull { it.key == focusedKey } ?: all.firstOrNull { it.state(now) == GameState.LIVE } ?: all.firstOrNull()

    Box(Modifier.fillMaxWidth().height(HERO_HEIGHT + 40.dp).background(Brush.verticalGradient(0f to Color(0xFF0E3B24), 1f to Tokens.Background)))
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(HERO_HEIGHT)) { focused?.let { GameHero(it, now) } }
        if (games != null) StreamRows(Modifier.weight(1f).onFocusChanged { onFocus(it.hasFocus) }, rowsFocus) { rows ->
            fun section(state: GameState, name: String) {
                val here = all.filter { it.state(now) == state }
                if (here.isNotEmpty()) rows.row(state.name) {
                    CardRow(name, state.name) {
                        itemsIndexed(here, key = { _, g -> g.key }) { i, g ->
                            GameCard(g, now, i == 0, { focusedKey = g.key }) {
                                if (g.channels.size == 1) scope.launch { playChannel(graph, nav, g.channels.first()) } else { choosing = g; chose = true }
                            }
                        }
                    }
                }
            }
            section(GameState.LIVE, t("On now"))
            section(GameState.PRE, t("Later today"))
            section(GameState.POST, t("Finished"))
            if (all.isEmpty()) rows.row("empty") { Note(t("No games in your playlist right now.")) }
        }
    }
    choosing?.let { g ->
        androidx.activity.compose.BackHandler { choosing = null }
        ChoiceDialog(g.title, g.channels.map { c -> Choice(c.name, false) { choosing = null; scope.launch { playChannel(graph, nav, c) } } }, tag = "stream_game_channels", onDismiss = { choosing = null })
    }
}

/** The score once it has one, else the time. */
private fun TodayGame.middle(now: Long): String {
    val h = game?.home?.score
    val a = game?.away?.score
    return if (state(now) != GameState.PRE && h != null && a != null) "$h - $a" else startMs?.let(::clockTime) ?: "x"
}

@Composable
private fun Badge(logo: String?, name: String?, size: Dp) = Box(Modifier.size(size), contentAlignment = Alignment.Center) {
    if (logo != null) RemoteImage(logo, Modifier.fillMaxSize(), ContentScale.Fit)
    else Box(Modifier.fillMaxSize(0.86f).background(Color.White.copy(alpha = 0.14f), androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
        Text(name.orEmpty().filter(Char::isLetter).take(3).uppercase(), style = TextStyle(color = Color.White, fontSize = (size.value * 0.24f).sp, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun LiveTag(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.background(LIVE_RED, androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp), maxLines = 1,
    style = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold),
)

/** Only ESPN's word makes it "live"; by the clock alone a late kick-off would be wrong. */
private fun TodayGame.liveText(): String? = game?.takeIf { it.state == GameState.LIVE }?.let { it.status ?: t("LIVE") }

@Composable
private fun GameHero(g: TodayGame, now: Long) {
    Column(
        Modifier.fillMaxSize().padding(start = STREAM_START, end = STREAM_START, top = 62.dp, bottom = 10.dp).testTag("stream_game_hero"),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (g.home != null && g.away != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            HeroSide(g.game?.home?.logo, g.home)
            Column(Modifier.width(200.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(g.middle(now), maxLines = 1, style = TextStyle(color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Black))
                g.liveText()?.let { LiveTag(it) } ?: g.game?.takeIf { it.state == GameState.POST }?.let { Text(t("Finished"), style = TextStyle(color = Tokens.TextSecondary, fontSize = 13.sp)) }
            }
            HeroSide(g.game?.away?.logo, g.away)
        } else {
            Text(g.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center))
            g.startMs?.let { Text(clockTime(it), style = TextStyle(color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)) }
        }
        Text(
            if (g.channels.size == 1) g.channels.first().name else tf("%d channels", g.channels.size), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(color = Tokens.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium),
        )
    }
}

@Composable
private fun HeroSide(logo: String?, name: String) = Column(Modifier.width(220.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Badge(logo, name, 96.dp)
    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold))
}

@Composable
private fun GameCard(g: TodayGame, now: Long, first: Boolean, onFocus: () -> Unit, onClick: () -> Unit) = TvCard(g.title, "stream_game_${g.key}", first, onFocus, onClick) {
    if (g.home != null && g.away != null) Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Badge(g.game?.home?.logo, g.home, 50.dp)
        Text(g.middle(now), maxLines = 1, style = TextStyle(color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black))
        Badge(g.game?.away?.logo, g.away, 50.dp)
    } else {
        // A fight night, a race: the channel's own picture, else its time.
        val logo = g.channels.first().logoUrl
        if (!logo.isNullOrBlank()) RemoteImage(logo, Modifier.fillMaxSize().padding(18.dp), ContentScale.Fit)
        else Text(g.startMs?.let(::clockTime) ?: g.title, Modifier.align(Alignment.Center).padding(12.dp), maxLines = 2, style = TextStyle(color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black))
    }
    g.liveText()?.let { LiveTag(it, Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) }
}

/** A plain card with its name under it, for channels and games. */
@Composable
private fun TvCard(label: String, tag: String, first: Boolean, onFocus: () -> Unit, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Column(Modifier.width(CARD_WIDTH), horizontalAlignment = Alignment.CenterHorizontally) {
        FocusSurface(
            onClick, Modifier.fillMaxWidth().height(CARD_HEIGHT).testTag(tag).leftToMenu(first).onFocusChanged { if (it.hasFocus) onFocus() },
            shape = CARD_SHAPE, container = Tokens.Raised, focusedContainer = Tokens.Raised, scale = 1.08f, ring = Color.White, content = content,
        )
        Text(
            label, Modifier.padding(top = 9.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
        )
    }
}

// --- Favorites and History

/** Channels first, then films and series: the viewer's favourites, or ([history]) what they watched. */
@Composable
internal fun SavedContent(pid: Long, livePid: Long, history: Boolean, rowsFocus: FocusRequester, onFocus: (Boolean) -> Unit, onReady: () -> Unit) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val vod = graph.db.vod()
    val channels by produceState<List<ChannelEntity>?>(null, livePid, history) {
        value = runCatching { graph.channels.list(livePid, if (history) Category.Recent else Category.Favorites).take(40) }.getOrDefault(emptyList())
    }
    val watched by remember(pid) { vod.history(pid, 60) }.collectAsStateWithLifecycle(null)
    val listFilms by remember(pid) { vod.markedMovies(pid, LibraryRepository.MY_LIST) }.collectAsStateWithLifecycle(null)
    val listSeries by remember(pid) { vod.markedSeries(pid, LibraryRepository.MY_LIST) }.collectAsStateWithLifecycle(null)
    val favFilms by remember(pid) { vod.markedMovies(pid, LibraryRepository.FAVORITE) }.collectAsStateWithLifecycle(null)
    val favSeries by remember(pid) { vod.markedSeries(pid, LibraryRepository.FAVORITE) }.collectAsStateWithLifecycle(null)
    val newEpisodes by remember(pid) { newEpisodesOf(graph, pid) }.collectAsStateWithLifecycle(emptyList())
    val loaded = channels != null && watched != null && listFilms != null && listSeries != null && favFilms != null && favSeries != null
    LaunchedEffect(loaded) { if (loaded) onReady() }

    val art = remember { mutableStateMapOf<String, TitleArt>() }
    var focused by remember { mutableStateOf<Any?>(null) }
    var hero by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(focused) { focused?.let { if (hero != null) delay(250); hero = it } }
    LaunchedEffect(hero) { hero?.let { loadArt(graph, pid, it, withDetails = true, art) } }
    val title = hero?.takeIf { it is MovieEntity || it is SeriesEntity }

    HeroPicture(title?.let { art[artKey(it)] })
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(HERO_HEIGHT)) {
            if (title != null) HeroText(title, art[artKey(title)])
            else (hero as? ChannelEntity)?.let { ChannelHero(it) }
        }
        if (loaded) StreamRows(Modifier.weight(1f).onFocusChanged { onFocus(it.hasFocus) }, rowsFocus) { rows ->
            val live = channels.orEmpty()
            if (live.isNotEmpty()) rows.row("channels") {
                CardRow(if (history) t("Recent channels") else t("Favorite channels"), "channels") {
                    itemsIndexed(live, key = { _, c -> c.id }) { i, c ->
                        TvCard(c.name, "stream_channel_$i", i == 0, { focused = c }, { scope.launch { playChannel(graph, nav, c) } }) { ChannelPicture(c) }
                    }
                }
            }
            fun titles(key: String, name: String, items: List<Any>) {
                if (items.isNotEmpty()) rows.row(key) {
                    TitleCards(name, key, items, art, newEpisodes, false, { focused = it }, { loadArt(graph, pid, it, withDetails = false, art) }, { open(nav, pid, it) }, null)
                }
            }
            val seen = watched.orEmpty()
            if (history) {
                if (seen.isNotEmpty()) rows.row("watched") {
                    ResumeCards(t("Movies and series watched"), pid, seen.map { Resume(it) }, { focused = it }, null) { r -> scope.launch { resumeTitle(graph, nav, pid, r) } }
                }
                if (live.isEmpty() && seen.isEmpty()) rows.row("empty") { Note(t("Nothing watched yet.")) }
            } else {
                val list = listFilms.orEmpty() + listSeries.orEmpty()
                val fav = favFilms.orEmpty() + favSeries.orEmpty()
                titles("favorites", t("Favorite movies and series"), fav)
                titles("mylist", t("My list"), list)
                if (live.isEmpty() && list.isEmpty() && fav.isEmpty()) rows.row("empty") {
                    Note(t("Nothing here yet. Hold OK on a channel in the guide, or use My list and Favorite on a film's page."))
                }
            }
        }
    }
}

private fun open(nav: Navigator, pid: Long, title: Any) {
    when (title) {
        is MovieEntity -> nav.push(Screen.MovieDetails(pid, title.streamId))
        is SeriesEntity -> nav.push(Screen.SeriesDetails(pid, title.seriesId))
    }
}

@Composable
private fun BoxScope.ChannelPicture(c: ChannelEntity) {
    val logo = c.logoUrl?.ifBlank { null } ?: c.logoFallback
    if (logo != null) RemoteImage(logo, Modifier.fillMaxSize().padding(20.dp), ContentScale.Fit)
    else Text(c.name, Modifier.align(Alignment.Center).padding(12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
}

@Composable
private fun ChannelHero(c: ChannelEntity) = Column(
    Modifier.fillMaxWidth().fillMaxHeight().padding(start = STREAM_START, top = 62.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
) {
    (c.logoUrl?.ifBlank { null } ?: c.logoFallback)?.let { RemoteImage(it, Modifier.width(200.dp).height(86.dp), ContentScale.Fit, Alignment.BottomStart) }
    Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold))
    c.groupName?.let { Text(it, maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)) }
}
