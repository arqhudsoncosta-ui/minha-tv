package app.tiviate.ui.profiles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.tiviate.data.Avatars
import app.tiviate.data.PhoneLink
import app.tiviate.data.db.ProfileEntity
import app.tiviate.ui.LocalGraph
import app.tiviate.ui.components.ActionButton
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.components.PhonePanel
import app.tiviate.ui.organise.TextInputDialog
import app.tiviate.ui.player.Choice
import app.tiviate.ui.player.ChoiceDialog
import app.tiviate.ui.player.focusSoon
import app.tiviate.ui.t
import app.tiviate.ui.theme.Tokens
import kotlinx.coroutines.launch

private val COLORS = listOf(0xFF3D5AFE, 0xFFE5273C, 0xFF00897B, 0xFFF57C00, 0xFF8E24AA, 0xFF43A047, 0xFF0288D1, 0xFFD81B60).map { Color(it) }

/** [profile]'s photo, its emoji, or its first letter on a colour of its own. */
@Composable
fun Avatar(profile: ProfileEntity?, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val id = profile?.id ?: 0
    val version = Avatars.version
    val photo = remember(id, version) { if (profile == null) null else Avatars.photo(context, id) }
    val emoji = remember(id, version) { if (profile == null) null else Avatars.emoji(context, id) }
    Box(modifier.size(size).clip(CircleShape).background(COLORS[(id % COLORS.size).toInt()]), contentAlignment = Alignment.Center) {
        if (photo != null) coil3.compose.AsyncImage(photo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(
            emoji ?: profile?.name?.firstOrNull()?.uppercase() ?: "?",
            style = TextStyle(color = Color.White, fontSize = (size.value * if (emoji != null) 0.52f else 0.42f).sp, fontWeight = FontWeight.Bold),
        )
    }
}

private enum class Step { NONE, MENU, EMOJI, PHONE, NAME, DELETE }

/**
 * "Who's watching?" on TV: everyone's picture in a row. OK switches ([onPick]); with "Edit" on, OK opens that person's
 * photo, avatar, name and removal instead. Each has their own favourites, history and My list.
 */
@Composable
internal fun UserPicker(profiles: List<ProfileEntity>, active: ProfileEntity?, onPick: (ProfileEntity) -> Unit, onClose: () -> Unit) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<ProfileEntity?>(null) }
    var step by remember { mutableStateOf(Step.NONE) }
    var adding by remember { mutableStateOf(false) }
    val open = adding || step != Step.NONE
    LaunchedEffect(open, profiles.isNotEmpty()) { if (!open && profiles.isNotEmpty()) focusSoon(first) }
    fun done() { step = Step.NONE; target = null }

    val who = target
    when {
        adding -> TextInputDialog(t("Add user"), t("Name"), "", onSave = { name ->
            adding = false
            graph.appScope.launch { graph.profiles.add(name.trim().ifEmpty { t("Profile") }, false, emptySet()) }
        }, onCancel = { adding = false }, tag = "user_name_dialog")
        who != null && step == Step.NAME -> TextInputDialog(t("Rename"), t("Name"), who.name, onSave = { name ->
            graph.appScope.launch { graph.profiles.rename(who.id, name.trim().ifEmpty { who.name }) }
            done()
        }, onCancel = ::done, tag = "user_name_dialog")
        who != null && step == Step.PHONE -> {
            BackHandler { done() }
            val back = remember { FocusRequester() }
            LaunchedEffect(Unit) { focusSoon(back) }
            var problem by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxSize().background(Tokens.Background).padding(24.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                PhonePanel(PhoneLink.Form.PHOTO, { fields -> if (Avatars.setPhoto(context, who.id, fields["photo"].orEmpty())) done() else problem = true }, Modifier.width(520.dp))
                if (problem) Text(t("That file isn't a picture this TV can read."), style = TextStyle(color = Tokens.Danger, fontSize = Tokens.BodySize))
                ActionButton(t("Cancel"), ::done, Modifier.focusRequester(back))
            }
        }
        who != null && step == Step.EMOJI -> {
            BackHandler { done() }
            ChoiceDialog(t("Choose an avatar"), Avatars.EMOJI.map { e -> Choice(e, e == Avatars.emoji(context, who.id)) { Avatars.setEmoji(context, who.id, e); done() } }, tag = "user_emoji", onDismiss = ::done)
        }
        who != null && step == Step.DELETE -> {
            BackHandler { done() }
            ChoiceDialog(
                app.tiviate.ui.tf("Remove %s, with their favorites and history?", who.name),
                listOf(
                    Choice(t("Cancel"), false) { done() },
                    Choice(t("Delete"), false) { graph.appScope.launch { graph.profiles.delete(who.id); Avatars.remove(context, who.id) }; done() },
                ),
                tag = "user_delete", onDismiss = ::done,
            )
        }
        who != null && step == Step.MENU -> {
            BackHandler { done() }
            ChoiceDialog(
                who.name,
                buildList {
                    add(Choice(t("Photo from your phone"), false) { step = Step.PHONE })
                    add(Choice(t("Choose an avatar"), false) { step = Step.EMOJI })
                    if (Avatars.photo(context, who.id) != null || Avatars.emoji(context, who.id) != null) add(Choice(t("Remove the picture"), false) { Avatars.remove(context, who.id); done() })
                    add(Choice(t("Rename"), false) { step = Step.NAME })
                    if (who.id != active?.id) add(Choice(t("Delete"), false) { step = Step.DELETE })
                },
                tag = "user_menu", onDismiss = ::done,
            )
        }
        else -> Column(
            Modifier.fillMaxSize().background(Tokens.Background).testTag("user_picker").focusGroup(),
            Arrangement.spacedBy(30.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            Text(if (editing) t("Who do you want to edit?") else t("Who's watching?"), style = TextStyle(color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(22.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 40.dp, vertical = 10.dp)) {
                itemsIndexed(profiles, key = { _, p -> p.id }) { i, p ->
                    val here = if (active == null) i == 0 else p.id == active.id
                    Column(Modifier.width(120.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                        FocusSurface(
                            { if (editing) { target = p; step = Step.MENU } else onPick(p) },
                            Modifier.size(108.dp).testTag("user_$i").then(if (here) Modifier.focusRequester(first) else Modifier),
                            shape = CircleShape, scale = 1.12f, ring = Color.White,
                        ) { Avatar(p, 108.dp) }
                        Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = if (p.id == active?.id) Color.White else Tokens.TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
                    }
                }
            }
            // A kids profile neither adds nor changes anyone: leaving it needs the PIN.
            if (active?.kids != true) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ActionButton(t("Add user"), { adding = true }, tag = "user_add")
                ActionButton(if (editing) t("Done") else t("Edit photo and name"), { editing = !editing }, tag = "user_edit")
                ActionButton(t("Back"), onClose, tag = "user_close")
            }
        }
    }
}
