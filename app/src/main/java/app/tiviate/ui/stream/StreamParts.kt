@file:OptIn(ExperimentalFoundationApi::class)

package app.tiviate.ui.stream

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.tiviate.AppGraph
import app.tiviate.core.meta.Kind
import app.tiviate.core.meta.TitleCleaner
import app.tiviate.data.Resume
import app.tiviate.data.db.MovieEntity
import app.tiviate.data.db.SeriesEntity
import app.tiviate.ui.LocalGraph
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.components.ProgressLine
import app.tiviate.ui.components.RemoteImage
import app.tiviate.ui.library.NewEpisodesTag
import app.tiviate.ui.library.runtime
import app.tiviate.ui.t
import app.tiviate.ui.theme.ThemeState
import app.tiviate.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Where the text and the first card start. A TV draws 960 × 540 dp. */
internal val STREAM_START = 40.dp
internal val HERO_HEIGHT = 284.dp
internal val CARD_WIDTH = 200.dp
internal val CARD_HEIGHT = 112.dp
/** A row's name over its cards: the focused card always stops this far below the rows' top. */
private val ROW_NAME = 34.dp
internal val ROW_HEIGHT = ROW_NAME + CARD_HEIGHT + 34.dp
internal val CARD_SHAPE = RoundedCornerShape(10.dp)

/** What is shown of a title besides its list entry: TMDB's (with the viewer's key), else the provider's. */
internal data class TitleArt(
    val logo: String? = null, val wide: String? = null, val poster: String? = null, val plot: String? = null,
    val rating: String? = null, val year: String? = null, val genre: String? = null, val length: String? = null,
    /** The provider's film details were asked for (only for the large title). */
    val complete: Boolean = false,
)

internal fun artKey(title: Any): String = when (title) {
    is MovieEntity -> "m${title.streamId}"
    is SeriesEntity -> "s${title.seriesId}"
    else -> ""
}

/** Fills [art] for [title]; TMDB's answers are kept two weeks in the database, the provider's one week. */
internal suspend fun loadArt(graph: AppGraph, pid: Long, title: Any, withDetails: Boolean, art: MutableMap<String, TitleArt>) {
    val key = artKey(title)
    val known = art[key]
    if (known != null && (known.complete || !withDetails)) return
    when (title) {
        is SeriesEntity -> {
            val m = graph.meta.titleInfo(Kind.TV, title.name, title.year?.toIntOrNull())
            art[key] = TitleArt(
                logo = graph.meta.image(m?.logo, "w500"), wide = graph.meta.image(m?.backdrop, "w1280") ?: title.backdrop, poster = title.cover,
                plot = title.plot?.ifBlank { null } ?: m?.overview, rating = title.rating ?: m?.rating?.toString(),
                year = title.year, genre = title.genre?.ifBlank { null } ?: m?.genres?.joinToString(", "), complete = true,
            )
        }
        is MovieEntity -> {
            val m = graph.meta.titleInfo(Kind.MOVIE, title.name, null)
            val fromTmdb = TitleArt(
                logo = graph.meta.image(m?.logo, "w500"), wide = graph.meta.image(m?.backdrop, "w1280"), poster = title.poster, plot = m?.overview,
                rating = title.rating ?: m?.rating?.toString(), year = TitleCleaner.year(title.name)?.toString(), genre = m?.genres?.joinToString(", "),
            )
            art[key] = fromTmdb
            if (!withDetails) return
            val d = graph.playlists.get(pid)?.let { graph.library.movieDetails(it, title.streamId) }
            art[key] = fromTmdb.copy(
                wide = fromTmdb.wide ?: d?.backdrop, plot = d?.plot?.ifBlank { null } ?: fromTmdb.plot, rating = fromTmdb.rating ?: d?.rating,
                year = d?.year ?: fromTmdb.year, genre = d?.genre?.ifBlank { null } ?: fromTmdb.genre, length = d?.durationSec?.takeIf { it > 0 }?.let { runtime(it) },
                complete = true,
            )
        }
    }
}

/** The title's picture at the top right, fading to the left (the text) and down (the rows). */
@Composable
internal fun HeroPicture(art: TitleArt?) {
    // Until a film's details have come, no poster: it would show for a moment and give way to the wide picture.
    val url = art?.wide ?: art?.poster?.takeIf { art.complete }
    Crossfade(url, animationSpec = if (ThemeState.animations) tween(400) else snap(), label = "stream hero") { image ->
        if (image != null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
            Box(Modifier.fillMaxWidth(0.68f).fillMaxHeight(0.66f)) {
                RemoteImage(image, Modifier.fillMaxSize(), alignment = Alignment.TopCenter)
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Tokens.Background, 0.45f to Tokens.Background.copy(alpha = 0.25f), 0.7f to Color.Transparent)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Tokens.Background.copy(alpha = 0.45f), 0.25f to Color.Transparent, 0.6f to Color.Transparent, 1f to Tokens.Background)))
            }
        }
    }
}

/** The title's logo (or its name), description and facts. */
@Composable
internal fun HeroText(title: Any, art: TitleArt?) {
    val name = when (title) { is MovieEntity -> title.name; is SeriesEntity -> title.name; else -> "" }
    // The logo is on its way: the name shows only if it takes long, not for a blink before it.
    var late by remember(title) { mutableStateOf(false) }
    LaunchedEffect(title) { delay(900); late = true }
    Column(
        Modifier.fillMaxWidth().fillMaxHeight().padding(start = STREAM_START, top = 62.dp, bottom = 10.dp).testTag("stream_hero"),
        verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.Bottom),
    ) {
        if (art?.logo != null) RemoteImage(art.logo, Modifier.width(270.dp).height(92.dp), ContentScale.Fit, Alignment.BottomStart)
        else if (art != null || late) Text(
            TitleCleaner.clean(name), Modifier.fillMaxWidth(0.55f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = TextStyle(color = Color.White, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold),
        )
        art?.plot?.let {
            Text(
                it, Modifier.fillMaxWidth(0.62f), maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, shadow = SOFT_SHADOW),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val rating = art?.rating?.trim()?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0 }?.let { "%.1f".format(it) }
            listOfNotNull(art?.year?.take(4)?.ifBlank { null }, rating, art?.genre, art?.length).forEach { Fact(it) }
        }
    }
}

@Composable
private fun Fact(text: String) = Text(
    text, Modifier.background(Color.White.copy(alpha = 0.18f), FACT_SHAPE).border(1.dp, Color.White.copy(alpha = 0.7f), FACT_SHAPE).padding(horizontal = 6.dp, vertical = 2.dp),
    maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
)

private val FACT_SHAPE = RoundedCornerShape(4.dp)
internal val SOFT_SHADOW = Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 8f)

/** Puts the focus on the top menu: Left on a row's first card goes there. */
internal val LocalToMenu = staticCompositionLocalOf<() -> Unit> { {} }

/** Only a fresh press: holding Left to run back along a row stops at its first card. */
@Composable
internal fun Modifier.leftToMenu(first: Boolean): Modifier {
    if (!first) return this
    val toMenu = LocalToMenu.current
    return onPreviewKeyEvent { e ->
        if (e.key != Key.DirectionLeft) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) toMenu()
        true
    }
}

/** A row of films and series; [ranked]: numbered, as today's most watched. */
@Composable
internal fun TitleCards(
    name: String, key: String, titles: List<Any>, art: Map<String, TitleArt>, newEpisodes: List<Long>, ranked: Boolean,
    onFocus: (Any) -> Unit, load: suspend (Any) -> Unit, onOpen: (Any) -> Unit, showAll: (() -> Unit)?,
) = CardRow(name, key) {
    itemsIndexed(titles, key = { _, it -> artKey(it) }) { i, title ->
        val a = art[artKey(title)]
        // Only a card that stays in view asks for its picture.
        LaunchedEffect(title) { delay(200); load(title) }
        val series = title as? SeriesEntity
        WideCard(
            label = TitleCleaner.clean(series?.name ?: (title as MovieEntity).name),
            wide = a?.wide ?: series?.backdrop, poster = series?.cover ?: (title as? MovieEntity)?.poster,
            tag = "stream_${key}_$i", first = i == 0, onFocus = { onFocus(title) }, onClick = { onOpen(title) },
        ) {
            if (ranked) Text(
                "#${i + 1}", Modifier.align(Alignment.CenterStart).padding(start = 14.dp),
                style = TextStyle(color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Black, shadow = Shadow(Color.Black.copy(alpha = 0.5f), blurRadius = 14f)),
            )
            if (series != null && series.seriesId in newEpisodes) NewEpisodesTag("stream_new_${series.seriesId}", Modifier.align(Alignment.TopStart))
        }
    }
    if (showAll != null) item(key = "all") {
        FocusSurface(showAll, Modifier.width(CARD_WIDTH).height(CARD_HEIGHT).testTag("stream_all_$key"), shape = CARD_SHAPE, scale = 1.06f, ring = Color.White) {
            Text(t("Show all"), Modifier.align(Alignment.Center), style = TextStyle(color = Color.White, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
        }
    }
}

/** What the viewer is in the middle of, with how far they are; hold OK for its menu. */
@Composable
internal fun ResumeCards(name: String, pid: Long, cards: List<Resume>, onFocus: (Any) -> Unit, onHold: ((Resume) -> Unit)?, onOpen: (Resume) -> Unit) {
    val vod = LocalGraph.current.db.vod()
    val scope = rememberCoroutineScope()
    CardRow(name, "resume") {
        itemsIndexed(cards, key = { _, r -> r.progress.itemKey }) { i, r ->
            val p = r.progress
            // The film or series behind the card, for its name, its picture and the large title.
            var title by remember(p.itemKey) { mutableStateOf<Any?>(null) }
            LaunchedEffect(p.itemKey) {
                title = p.seriesId?.let { vod.seriesItem(pid, it) } ?: p.itemKey.removePrefix("movie:").toLongOrNull()?.let { vod.movie(pid, it) }
            }
            val series = title as? SeriesEntity
            WideCard(
                label = r.next?.title ?: p.title, wide = r.next?.poster ?: series?.backdrop, poster = p.poster,
                tag = "stream_resume_$i", first = i == 0,
                onFocus = { scope.launch { withTimeoutOrNull(1_000) { while (title == null) withFrameNanos { } }; title?.let(onFocus) } },
                onHold = onHold?.let { { it(r) } }, onClick = { onOpen(r) },
            ) {
                if (r.next == null && !p.finished) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
                    ProgressLine((p.positionMs.toFloat() / p.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f), color = Color.White)
                }
            }
        }
    }
}

/** A wide picture with the title under it. No wide picture: the poster whole, over itself darkened. */
@Composable
private fun WideCard(
    label: String, wide: String?, poster: String?, tag: String, first: Boolean, onFocus: () -> Unit, onClick: () -> Unit, onHold: (() -> Unit)? = null,
    over: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    Column(Modifier.width(CARD_WIDTH), horizontalAlignment = Alignment.CenterHorizontally) {
        FocusSurface(
            onClick, Modifier.fillMaxWidth().height(CARD_HEIGHT).testTag(tag).leftToMenu(first).onFocusChanged { if (it.hasFocus) onFocus() }, onLongClick = onHold,
            shape = CARD_SHAPE, container = Tokens.Raised, focusedContainer = Tokens.Raised, scale = 1.08f, ring = Color.White,
        ) {
            if (!wide.isNullOrBlank()) RemoteImage(wide, Modifier.fillMaxSize())
            else {
                RemoteImage(poster, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f)))
                RemoteImage(poster, Modifier.fillMaxSize(), ContentScale.Fit)
            }
            over()
        }
        Text(
            label, Modifier.padding(top = 9.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
        )
    }
}

/** Scrolls so that what takes the focus always stops [at] from the list's start: the cards move, the focus stays. */
private fun pinned(at: Float) = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - at
}

@Composable
private fun pinnedAt(at: Dp): BringIntoViewSpec {
    val px = with(LocalDensity.current) { at.toPx() }
    return remember(px) { pinned(px) }
}

@Composable
internal fun CardRow(name: String, key: String, cards: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column {
        Text(name, Modifier.height(ROW_NAME).padding(start = STREAM_START, top = 4.dp), maxLines = 1, style = TextStyle(color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold))
        CompositionLocalProvider(LocalBringIntoViewSpec provides pinnedAt(STREAM_START)) {
            LazyRow(
                Modifier.fillMaxWidth().testTag("stream_row_$key"),
                // Room at the end, so the last card stops in the same place too.
                contentPadding = PaddingValues(start = STREAM_START, end = 720.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), content = cards,
            )
        }
    }
}

internal fun interface RowSink { fun row(key: String, content: @Composable () -> Unit) }

/**
 * The rows, moved through with Up and Down. A row that has scrolled away can't take the focus, so Up would go past it to
 * the menu (found in Movies & Series): the row above comes into view first, then takes it.
 */
@Composable
internal fun StreamRows(modifier: Modifier, focus: FocusRequester, content: (RowSink) -> Unit) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var focusedRow by remember { mutableStateOf<String?>(null) }
    val retrying = remember { booleanArrayOf(false) }
    Box(
        modifier.fillMaxWidth()
            .focusProperties {
                onExit = {
                    val at = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == focusedRow }?.index
                    if (requestedFocusDirection == FocusDirection.Up && at != null && at > 0) {
                        cancelFocusChange()
                        if (!retrying[0]) scope.launch {
                            list.scrollToItem(at - 1)
                            withTimeoutOrNull(1_000) {
                                while ((list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == at - 1 }?.size ?: 0) <= 0) withFrameNanos { }
                            }
                            retrying[0] = true
                            focusManager.moveFocus(FocusDirection.Up)
                            retrying[0] = false
                        }
                    }
                }
            }
            .focusGroup(),
    ) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides pinnedAt(ROW_NAME)) {
            LazyColumn(
                Modifier.fillMaxSize().testTag("stream_rows").focusRequester(focus).focusRestorer().focusGroup(),
                state = list, verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 80.dp),
            ) {
                content(RowSink { key, row ->
                    item(key = key) { Box(Modifier.onFocusChanged { if (it.hasFocus) focusedRow = key }.focusGroup()) { row() } }
                })
            }
        }
    }
}
