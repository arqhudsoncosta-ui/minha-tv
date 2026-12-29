package app.tiviate.ui.stream

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.tiviate.data.db.ProfileEntity
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.player.focusSoon
import app.tiviate.ui.profiles.Avatar
import app.tiviate.ui.t
import app.tiviate.ui.theme.Tokens

/** One line of the side menu; [here]: the section that is open. */
internal class DrawerItem(val icon: ImageVector, val label: String, val tag: String, val here: Boolean = false, val onClick: () -> Unit)

/**
 * The side menu, over the page: who is watching at the top (OK changes them), the sections, then the app's own actions.
 * Right and Back close it ([onClose]); the focus doesn't leave it otherwise.
 */
@Composable
internal fun SideDrawer(profile: ProfileEntity?, sections: List<DrawerItem>, actions: List<DrawerItem>, onProfile: () -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.9f), 1f to Color.Black.copy(alpha = 0.35f)))) {
        Column(
            Modifier.width(290.dp).fillMaxHeight().background(Tokens.Surface, RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp))
                .focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Right) onClose(); cancelFocusChange() } }
                .focusGroup().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 16.dp).testTag("stream_drawer"),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            FocusSurface(onProfile, Modifier.fillMaxWidth().testTag("drawer_profile"), container = Color.Transparent, focusedContainer = Color.White.copy(alpha = 0.18f), scale = 1f, ring = Color.White) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Avatar(profile, 42.dp)
                    Column {
                        Text(profile?.name ?: t("User"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                        Text(t("Change user"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                    }
                }
            }
            Line()
            sections.forEach { Entry(it, if (it.here) Modifier.focusRequester(first) else Modifier) }
            Line()
            actions.forEach { Entry(it, Modifier) }
        }
    }
}

@Composable
private fun Line() = Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp).height(1.dp).background(Color.White.copy(alpha = 0.12f)))

@Composable
private fun Entry(item: DrawerItem, modifier: Modifier) {
    FocusSurface(
        item.onClick, modifier.fillMaxWidth().testTag(item.tag), shape = Tokens.SmallShape, scale = 1f, ring = Color.White,
        container = if (item.here) Color.White.copy(alpha = 0.1f) else Color.Transparent, focusedContainer = Color.White.copy(alpha = 0.22f),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(item.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Text(item.label, maxLines = 1, style = TextStyle(color = Color.White, fontSize = Tokens.BodySize, fontWeight = if (item.here) FontWeight.Bold else FontWeight.Medium))
        }
    }
}
