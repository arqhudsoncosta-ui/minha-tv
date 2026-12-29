package app.tiviate.ui.stream

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.tiviate.AppGraph
import app.tiviate.BuildConfig
import app.tiviate.core.match.MatchName
import app.tiviate.core.meta.Kind
import app.tiviate.data.AppSettings
import app.tiviate.data.LibraryRepository
import app.tiviate.data.MetaRepository
import app.tiviate.data.Parental
import app.tiviate.data.Resume
import app.tiviate.data.db.LibraryCategory
import app.tiviate.data.db.MovieEntity
import app.tiviate.data.db.ProfileEntity
import app.tiviate.data.db.SeriesEntity
import app.tiviate.data.update.UpdateChecker
import app.tiviate.ui.LocalGraph
import app.tiviate.ui.LocalNavigator
import app.tiviate.ui.LocalScreenActive
import app.tiviate.ui.Navigator
import app.tiviate.ui.Screen
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.components.UpdatePrompt
import app.tiviate.ui.guide.GuideLaunch
import app.tiviate.ui.library.EmptyLibrary
import app.tiviate.ui.library.ResumeMenu
import app.tiviate.ui.library.newEpisodesOf
import app.tiviate.ui.player.Toast
import app.tiviate.ui.player.focusSoon
import app.tiviate.ui.profiles.Avatar
import app.tiviate.ui.t
import app.tiviate.ui.tf
import app.tiviate.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class StreamSection { SEARCH, HOME, MOVIES, SERIES, GAMES, FAVORITES, HISTORY }

/** What the streaming home shows; the TV guide's menu sets it before it opens the home. */
object StreamNav {
    var section by mutableStateOf(StreamSection.HOME)

    /** The home is this device's start screen: a TV, and not in a kids profile (which has no films). */
    var enabled by mutableStateOf(false)

    /** Live TV was opened from the home's menu, not through the guide: Back in the player returns to the home. */
    var fromLive = false
}

/** Groups of films and of series on Home; the Movies and Series sections list all of them. */
private const val HOME_GROUPS = 4
private const val ROW_TITLES = 20

/**
 * The TV start screen: the menu along the top, the highlighted title large (its logo, description and facts over its
 * picture) and rows of wide cards, the row and the card with the focus always in the same place.
 */
@Composable
fun StreamHomeScreen() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val activity = LocalContext.current as? android.app.Activity
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(AppSettings())
    val libraryPid by remember(settings.activePlaylistId) { graph.library.libraryPlaylist(settings.activePlaylistId) }.collectAsStateWithLifecycle(null)
    val pid = libraryPid ?: settings.activePlaylistId
    val section = StreamNav.section

    val menuFocus = remember { FocusRequester() }
    val rowsFocus = remember { FocusRequester() }
    var menuFocused by remember { mutableStateOf(false) }
    var rowsFocused by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    // The focus goes to the rows when the screen opens and each time a section is picked.
    var enterRows by remember { mutableStateOf(true) }
    var toast by remember { mutableStateOf<String?>(null) }
    var lastBackAt by remember { mutableLongStateOf(0L) }

    // Until the rows are there the menu has the focus: the remote never does nothing.
    LaunchedEffect(Unit) { if (!ready) focusSoon(menuFocus) }
    LaunchedEffect(enterRows, ready) {
        if (!enterRows || !ready) return@LaunchedEffect
        withTimeoutOrNull(1_500) {
            while (!rowsFocused) { runCatching { rowsFocus.requestFocus() }; withFrameNanos { } }
        }
        enterRows = false
    }
    var drawer by remember { mutableStateOf(false) }
    var drawerUsed by remember { mutableStateOf(false) }
    // Closed: back to the card it was opened from.
    LaunchedEffect(drawer) { if (drawer) drawerUsed = true else if (drawerUsed) focusSoon(rowsFocus) }
    val profiles by graph.profiles.observe().collectAsStateWithLifecycle(emptyList())
    val profile = profiles.firstOrNull { settings.profiles && it.id == settings.activeProfileId }
    val scope = rememberCoroutineScope()
    val hasGames by remember(settings.activePlaylistId) {
        settings.activePlaylistId?.let { id -> graph.channels.groups(id).map { groups -> groups.any { MatchName.isGroup(it.name) } } } ?: flowOf(false)
    }.collectAsStateWithLifecycle(false)
    LaunchedEffect(toast) { if (toast != null) { delay(2_000); toast = null } }

    // Back goes up to the menu; there it leaves the app (after a second press, unless Settings turn that off).
    BackHandler(enabled = LocalScreenActive.current) {
        val now = System.currentTimeMillis()
        when {
            !menuFocused -> menuFocus.requestFocus()
            !settings.confirmExit || now - lastBackAt < 2_000 -> activity?.finish()
            else -> { lastBackAt = now; toast = t("Press Back again to exit") }
        }
    }

    Box(Modifier.fillMaxSize().background(Tokens.Background).testTag("stream_home")) {
        if (pid != null) key(pid, section) {
            val live = settings.activePlaylistId ?: pid
            CompositionLocalProvider(LocalToMenu provides { drawer = true }) {
                when (section) {
                    StreamSection.SEARCH -> SearchContent(pid, live, rowsFocus)
                    StreamSection.GAMES -> GamesContent(live, rowsFocus, { rowsFocused = it }) { ready = true }
                    StreamSection.FAVORITES, StreamSection.HISTORY ->
                        SavedContent(pid, live, section == StreamSection.HISTORY, rowsFocus, { rowsFocused = it }) { ready = true }
                    else -> StreamContent(pid, section, rowsFocus, onFocus = { rowsFocused = it }, onReady = { ready = true })
                }
            }
        }
        fun show(to: StreamSection) {
            if (to != section) ready = false
            StreamNav.section = to
            enterRows = true
        }
        fun live(guide: Boolean) {
            // The guide sits over the player: OK on the channel that plays goes back to it, fullscreen.
            GuideLaunch.fromVideo = false
            StreamNav.fromLive = !guide
            nav.replaceAll(Screen.Player)
            if (guide) nav.push(Screen.Guide)
        }
        // The first time, what is on this TV becomes the first person's.
        fun users() { scope.launch { if (!settings.profiles) graph.profiles.enable(t("User")); graph.askProfile.value = true } }
        TopMenu(section, hasGames, profile, menuFocus, Modifier.onFocusChanged { menuFocused = it.hasFocus }, ::show, ::live, ::users)
        if (drawer) {
            fun item(icon: ImageVector, label: String, tag: String, to: StreamSection) = DrawerItem(icon, t(label), tag, section == to) { drawer = false; show(to) }
            SideDrawer(
                profile,
                listOfNotNull(
                    item(Icons.Rounded.Search, "Search", "drawer_search", StreamSection.SEARCH),
                    item(Icons.Rounded.Home, "Home", "drawer_home", StreamSection.HOME),
                    DrawerItem(Icons.Rounded.LiveTv, t("Live"), "drawer_live") { drawer = false; live(false) },
                    DrawerItem(Icons.Rounded.CalendarMonth, t("Guide"), "drawer_guide") { drawer = false; live(true) },
                    item(Icons.Rounded.Movie, "Movies", "drawer_movies", StreamSection.MOVIES),
                    item(Icons.Rounded.VideoLibrary, "Series", "drawer_series", StreamSection.SERIES),
                    if (hasGames) item(Icons.Rounded.SportsSoccer, "Games", "drawer_games", StreamSection.GAMES) else null,
                    item(Icons.Rounded.Star, "Favorites", "drawer_favorites", StreamSection.FAVORITES),
                    item(Icons.Rounded.History, "History", "drawer_history", StreamSection.HISTORY),
                ),
                listOf(
                    DrawerItem(Icons.Rounded.Refresh, t("Update the playlist"), "drawer_playlist") {
                        drawer = false
                        toast = t("Updating your playlist…")
                        graph.appScope.launch { graph.playlists.syncAll() }
                    },
                    DrawerItem(Icons.Rounded.SystemUpdate, t("Update the app"), "drawer_update") {
                        drawer = false
                        toast = t("Looking for a new version…")
                        scope.launch {
                            val latest = UpdateChecker.latest(graph.http)
                            when {
                                latest == null -> toast = t("Couldn't check for updates")
                                UpdateChecker.isNewer(latest.version, BuildConfig.VERSION_NAME) -> { toast = null; UpdatePrompt.release = latest }
                                else -> toast = t("You have the latest version") + " (" + BuildConfig.VERSION_NAME + ")"
                            }
                        }
                    },
                    DrawerItem(Icons.Rounded.Settings, t("Settings"), "drawer_settings") { drawer = false; nav.push(Screen.Settings) },
                ),
                onProfile = { drawer = false; users() }, onClose = { drawer = false },
            )
        }
    }
    toast?.let { Toast(it) }
}

/** Search, Home, Live, Guide, Movies, Series, Games (when the playlist lists the day's), Favorites and History; the profile (when profiles are on) and Settings at the right. */
@Composable
private fun TopMenu(
    section: StreamSection, hasGames: Boolean, profile: ProfileEntity?, focus: FocusRequester, modifier: Modifier,
    onSection: (StreamSection) -> Unit, onLive: (guide: Boolean) -> Unit, onUsers: () -> Unit,
) {
    val nav = LocalNavigator.current
    Row(
        modifier.fillMaxWidth().padding(start = STREAM_START - 12.dp, end = 28.dp, top = 18.dp)
            // Up from any card lands on the open section, not on the nearest word.
            .focusProperties { onEnter = { focus.requestFocus() } }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuWord(t("Search"), "stream_search", section == StreamSection.SEARCH, focus) { onSection(StreamSection.SEARCH) }
        MenuWord(t("Home"), "stream_section_home", section == StreamSection.HOME, focus) { onSection(StreamSection.HOME) }
        MenuWord(t("Live"), "stream_live") { onLive(false) }
        MenuWord(t("Guide"), "stream_epg") { onLive(true) }
        MenuWord(t("Movies"), "stream_section_movies", section == StreamSection.MOVIES, focus) { onSection(StreamSection.MOVIES) }
        MenuWord(t("Series"), "stream_section_series", section == StreamSection.SERIES, focus) { onSection(StreamSection.SERIES) }
        if (hasGames || section == StreamSection.GAMES) MenuWord(t("Games"), "stream_section_games", section == StreamSection.GAMES, focus) { onSection(StreamSection.GAMES) }
        MenuWord(t("Favorites"), "stream_section_favorites", section == StreamSection.FAVORITES, focus) { onSection(StreamSection.FAVORITES) }
        MenuWord(t("History"), "stream_section_history", section == StreamSection.HISTORY, focus) { onSection(StreamSection.HISTORY) }
        Spacer(Modifier.weight(1f))
        RoundButton("stream_profile", onUsers) { Avatar(profile, 32.dp) }
        RoundButton("stream_settings", { nav.push(Screen.Settings) }) { Icon(Icons.Rounded.Settings, contentDescription = t("Settings"), tint = Color.White, modifier = Modifier.size(18.dp)) }
    }
}

/** The open section is a light pill with dark letters; the word with the focus has the white ring. */
@Composable
private fun MenuWord(label: String, tag: String, selected: Boolean = false, focus: FocusRequester? = null, onClick: () -> Unit) {
    FocusSurface(
        onClick = onClick,
        // One requester, always on the open section's word.
        modifier = Modifier.testTag(tag).then(if (selected && focus != null) Modifier.focusRequester(focus) else Modifier),
        shape = Tokens.PillShape,
        container = if (selected) Color.White.copy(alpha = 0.85f) else Color.Transparent,
        focusedContainer = if (selected) Color.White else Color.White.copy(alpha = 0.22f),
        scale = 1.06f, ring = Color.White,
    ) {
        Text(
            label, Modifier.padding(horizontal = 12.dp, vertical = 7.dp), maxLines = 1,
            style = TextStyle(color = if (selected) Color(0xFF1A1A1F) else Color.White, fontSize = Tokens.BodySize, fontWeight = if (selected) FontWeight.Medium else FontWeight.Bold),
        )
    }
}

@Composable
private fun RoundButton(tag: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    FocusSurface(
        onClick = onClick, modifier = Modifier.size(32.dp).testTag(tag), shape = CircleShape,
        container = Color.White.copy(alpha = 0.25f), focusedContainer = Color.White.copy(alpha = 0.5f), scale = 1.1f, ring = Color.White,
    ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() } }
}

/** Goes on with a card of Continue watching or History: the next episode, the series, or the film where it stopped. */
internal suspend fun resumeTitle(graph: AppGraph, nav: Navigator, pid: Long, r: Resume) {
    val p = r.progress
    r.next?.let { nav.push(Screen.VodPlayer(it)); return }
    p.seriesId?.let { nav.push(Screen.SeriesDetails(pid, it)); return }
    val streamId = p.itemKey.removePrefix("movie:").toLongOrNull() ?: return
    val playlist = graph.playlists.get(pid) ?: return
    val film = graph.db.vod().movie(pid, streamId) ?: return
    // A film seen to the end opens its page; so does a locked group's, which asks for the PIN.
    val locked = !graph.player.unlocked.value && Parental.libraryLocked(graph.settings.latest, pid, false, film.category)
    if (p.finished || locked) nav.push(Screen.MovieDetails(pid, streamId))
    else nav.push(Screen.VodPlayer(graph.library.moviePlay(playlist, film, p.positionMs)))
}

/** At most one change every second and a half: while a big list loads, each batch would draw the rows again. */
internal fun <T> Flow<T>.calm(): Flow<T> = transform { emit(it); delay(1_500) }

/** A group of films or of series, as the row [name]. */
private class GroupRow(val series: Boolean, val category: LibraryCategory, val name: String)

@Composable
private fun StreamContent(pid: Long, section: StreamSection, rowsFocus: FocusRequester, onFocus: (Boolean) -> Unit, onReady: () -> Unit) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val vod = graph.db.vod()
    val films = section != StreamSection.SERIES
    val shows = section != StreamSection.MOVIES

    // The lists come from the database only: the home opens at once, also while the provider doesn't answer.
    val resume by remember(pid) { graph.library.continueWatching(pid) }.collectAsStateWithLifecycle(emptyList())
    val newFilms by remember(pid) { (if (films) vod.recentMovies(pid, ROW_TITLES) else flowOf(emptyList())).calm() }.collectAsStateWithLifecycle(emptyList())
    val newSeries by remember(pid) { (if (shows) vod.heroSeries(pid, ROW_TITLES) else flowOf(emptyList())).calm() }.collectAsStateWithLifecycle(emptyList())
    val listFilms by remember(pid) { if (films) vod.markedMovies(pid, LibraryRepository.MY_LIST) else flowOf(emptyList()) }.collectAsStateWithLifecycle(emptyList())
    val listSeries by remember(pid) { if (shows) vod.markedSeries(pid, LibraryRepository.MY_LIST) else flowOf(emptyList()) }.collectAsStateWithLifecycle(emptyList())
    val filmGroups by remember(pid) { (if (films) vod.movieCategories(pid) else flowOf(emptyList())).calm() }.collectAsStateWithLifecycle(null)
    val seriesGroups by remember(pid) { (if (shows) vod.seriesCategories(pid) else flowOf(emptyList())).calm() }.collectAsStateWithLifecycle(null)
    val newEpisodes by remember(pid) { newEpisodesOf(graph, pid) }.collectAsStateWithLifecycle(emptyList())

    val loadingLibrary by remember(pid) { graph.playlists.libraryLoading.map { pid in it } }.collectAsStateWithLifecycle(false)
    // With a TMDB key: today's most watched that this playlist has. Null while they are looked up; again once a load ends.
    val services by remember { graph.meta.services }.collectAsStateWithLifecycle(null)
    val tmdb = services?.contains(MetaRepository.Service.TMDB)
    val trending by produceState<Map<Kind, List<Any>>?>(null, pid, tmdb, loadingLibrary) {
        if (tmdb == null) return@produceState
        val kinds = listOfNotNull(Kind.MOVIE.takeIf { films }, Kind.TV.takeIf { shows })
        value = if (!tmdb) emptyMap() else withTimeoutOrNull(4_000) {
            kinds.associateWith { graph.library.findInLibrary(pid, graph.meta.trending(it)).take(10) }
        }.orEmpty()
    }

    val resumeHere = remember(resume) { resume.filter { if (it.progress.seriesId != null) shows else films } }
    val myList = remember(listFilms, listSeries) { listFilms + listSeries }
    val groups = remember(filmGroups, seriesGroups) {
        val f = filmGroups.orEmpty().map { GroupRow(false, it, it.name ?: t("Other")) }
        val s = seriesGroups.orEmpty().map { GroupRow(true, it, it.name ?: t("Other")) }
        if (section != StreamSection.HOME) f + s
        // Home mixes them: a group of films, a group of series…
        else (0 until HOME_GROUPS).flatMap { i -> listOfNotNull(f.getOrNull(i), s.getOrNull(i)) }
    }
    val loaded = filmGroups != null && seriesGroups != null && trending != null
    LaunchedEffect(loaded) { if (loaded) onReady() }

    // The large title is the card with the focus, once the viewer stops on it (passing over ten cards must not load ten
    // large pictures on a TV stick).
    var focusedTitle by remember { mutableStateOf<Any?>(null) }
    var hero by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(focusedTitle) { focusedTitle?.let { if (hero != null) delay(250); hero = it } }

    val art = remember { mutableStateMapOf<String, TitleArt>() }
    suspend fun load(title: Any, withDetails: Boolean) = loadArt(graph, pid, title, withDetails, art)
    LaunchedEffect(hero) { hero?.let { load(it, withDetails = true) } }

    var holding by remember { mutableStateOf<Resume?>(null) }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(holding) { if (holding == null && held) focusSoon(rowsFocus) }
    var removing by remember { mutableStateOf<String?>(null) }
    // The card taken off had the focus: once it has gone, back into the rows.
    LaunchedEffect(removing, resumeHere) {
        if (removing != null && resumeHere.none { it.progress.itemKey == removing }) { removing = null; focusSoon(rowsFocus) }
    }

    fun open(title: Any) = when (title) {
        is MovieEntity -> nav.push(Screen.MovieDetails(pid, title.streamId))
        is SeriesEntity -> nav.push(Screen.SeriesDetails(pid, title.seriesId))
        else -> Unit
    }
    fun goOn(r: Resume) { scope.launch { resumeTitle(graph, nav, pid, r) } }

    HeroPicture(hero?.let { art[artKey(it)] })
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(HERO_HEIGHT)) { hero?.let { HeroText(it, art[artKey(it)]) } }
        if (loaded) StreamRows(Modifier.weight(1f).onFocusChanged { onFocus(it.hasFocus) }, rowsFocus) { rows ->
            fun titles(key: String, name: String, items: List<Any>, ranked: Boolean = false, showAll: (() -> Unit)? = null) {
                if (items.isNotEmpty()) rows.row(key) {
                    TitleCards(name, key, items, art, newEpisodes, ranked, { focusedTitle = it }, { load(it, withDetails = false) }, ::open, showAll)
                }
            }
            val watched = when (section) {
                StreamSection.HOME -> t("Continue watching")
                StreamSection.MOVIES -> t("Recently watched movies")
                else -> t("Recently watched series")
            }
            fun watchedRow() {
                if (resumeHere.isNotEmpty()) rows.row("resume") {
                    ResumeCards(watched, pid, resumeHere, onFocus = { focusedTitle = it }, onHold = { holding = it; held = true }, onOpen = ::goOn)
                }
            }
            if (section == StreamSection.HOME) watchedRow()
            titles("trending_series", t("Series trending today"), trending?.get(Kind.TV).orEmpty(), ranked = true)
            titles("trending_films", t("Movies trending today"), trending?.get(Kind.MOVIE).orEmpty(), ranked = true)
            if (section != StreamSection.HOME) watchedRow()
            titles("mylist", t("My list"), myList)
            titles("new_films", t("Recently added"), newFilms) { nav.push(Screen.LibraryAll(series = false, category = null, all = true, newest = true)) }
            titles("new_series", t("Recently updated series"), newSeries) { nav.push(Screen.LibraryAll(series = true, category = null, all = true, newest = true)) }
            groups.forEach { g ->
                val key = (if (g.series) "s:" else "m:") + g.category.name
                rows.row(key) {
                    // Each group asks for its own titles only when it comes into view.
                    val items by remember(pid, key) {
                        if (g.series) vod.seriesIn(pid, g.category.name, ROW_TITLES) else vod.moviesIn(pid, g.category.name, ROW_TITLES)
                    }.collectAsStateWithLifecycle(null)
                    val here = items
                    if (here == null) Box(Modifier.fillMaxWidth().height(ROW_HEIGHT)) // loading: the row's room
                    else if (here.isNotEmpty()) TitleCards(g.name, key, here, art, newEpisodes, false, { focusedTitle = it }, { load(it, withDetails = false) }, ::open) {
                        nav.push(Screen.LibraryAll(series = g.series, category = g.category.name, all = false))
                    }
                }
            }
            if (loadingLibrary) rows.row("loading") {
                val count by remember(pid) { graph.library.count(pid).calm() }.collectAsStateWithLifecycle(0)
                Text(
                    if (count > 0) tf("Loading films and series… %d so far", count) else t("Loading films and series…"),
                    Modifier.padding(start = STREAM_START, top = 12.dp).testTag("stream_loading"),
                    style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold),
                )
            }
            else if (groups.isEmpty()) rows.row("empty") { Box(Modifier.padding(horizontal = STREAM_START)) { EmptyLibrary(pid, series = section == StreamSection.SERIES) } }
        }
    }
    holding?.let { card -> ResumeMenu(card, onRemove = { removing = card.progress.itemKey }) { holding = null } }
}
