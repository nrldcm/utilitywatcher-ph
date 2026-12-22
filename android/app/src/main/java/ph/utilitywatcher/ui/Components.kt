package ph.utilitywatcher.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ph.utilitywatcher.Load
import ph.utilitywatcher.core.Kind
import ph.utilitywatcher.core.Status

/** Material Icons (Apache-2.0) beyond the small core set. */
object AppIcons {
    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black)).build()

    val Bolt = icon("Bolt", "M11,21h-1l1,-7H7.5c-0.88,0 -0.33,-0.75 -0.31,-0.78C8.48,10.94 10.42,7.54 13.01,3h1l-1,7h3.51c0.4,0 0.62,0.19 0.4,0.66C12.97,17.55 11,21 11,21z")
    val Drop = icon("Drop", "M12,2c-5.33,4.55 -8,8.48 -8,11.8 0,4.98 3.8,8.2 8,8.2s8,-3.22 8,-8.2C20,10.48 17.33,6.55 12,2z")
    val Trophy = icon("Trophy", "M19,5h-2V3H7v2H5C3.9,5 3,5.9 3,7v1c0,2.55 1.92,4.63 4.39,4.94 0.63,1.5 1.98,2.63 3.61,2.96V19H7v2h10v-2h-4v-3.1c1.63,-0.33 2.98,-1.46 3.61,-2.96C19.08,12.63 21,10.55 21,8V7C21,5.9 20.1,5 19,5zM5,8V7h2v3.82C5.84,10.4 5,9.3 5,8zM19,8c0,1.3 -0.84,2.4 -2,2.82V7h2V8z")
    val Chart = icon("Chart", "M5,9.2h3V19H5V9.2zM10.6,5h2.8v14h-2.8V5zM16.2,13H19v6h-2.8V13z")
}

val Kind.icon: ImageVector get() = if (this == Kind.ELECTRIC) AppIcons.Bolt else AppIcons.Drop

/** Big page title with a small line under it, and an optional round action. */
@Composable
fun PageTitle(title: String, subtitle: String, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action?.invoke()
    }
}

@Composable
fun AddButton(onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.Add, contentDescription = "Add a rate", tint = MaterialTheme.colorScheme.onSecondary) }
}

@Composable
fun BackBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = { Spacer(Modifier.size(48.dp)) }) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        }
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() })
        trailing()
    }
}

/** The teal card that leads a screen. */
@Composable
fun HeroCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    Surface(modifier.fillMaxWidth().clip(shape).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier), shape = shape, color = Brand.Teal, contentColor = Color.White) {
        Box {
            Canvas(Modifier.matchParentSize()) {
                // Quiet water-and-wire waves.
                drawCircle(Brand.TealDark, radius = size.width * 0.34f, center = Offset(size.width * 1.0f, size.height * 0.05f))
                drawCircle(Color.White.copy(alpha = 0.05f), radius = size.width * 0.22f, center = Offset(size.width * 0.92f, size.height * 1.05f))
            }
            Column(Modifier.padding(20.dp), content = content)
        }
    }
}

/** Soft panel used for everything that is not the hero. */
@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(padding),
        content = content,
    )
}

enum class Tone { TEAL, ORANGE, GREEN, RED, PLAIN }

@Composable
fun Tag(text: String, tone: Tone, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        Tone.TEAL -> cs.primaryContainer to cs.onPrimaryContainer
        Tone.ORANGE -> cs.secondaryContainer to cs.onSecondaryContainer
        Tone.GREEN -> cs.tertiaryContainer to cs.onTertiaryContainer
        Tone.RED -> cs.errorContainer to cs.onErrorContainer
        Tone.PLAIN -> cs.surfaceContainerHighest to cs.onSurfaceVariant
    }
    Text(text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1, modifier = modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 5.dp))
}

/** Solid orange tag for the hero card. */
@Composable
fun HeroTag(text: String) = Text(
    text, style = MaterialTheme.typography.labelMedium, color = Brand.Ink, maxLines = 1,
    modifier = Modifier.clip(CircleShape).background(Brand.Orange).padding(horizontal = 12.dp, vertical = 6.dp),
)

@Composable
fun StatusTag(s: Status) = Tag(s.label, when (s) { Status.PENDING -> Tone.ORANGE; Status.VERIFIED -> Tone.GREEN; Status.REJECTED -> Tone.RED; Status.SUPERSEDED -> Tone.PLAIN })

@Composable
fun KindBadge(kind: Kind, size: Dp = 44.dp) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = if (kind == Kind.ELECTRIC) cs.secondaryContainer to cs.onSecondaryContainer else cs.primaryContainer to cs.onPrimaryContainer
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Icon(kind.icon, contentDescription = kind.label, tint = fg, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun Avatar(name: String, size: Dp = 44.dp, tone: Tone = Tone.TEAL) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = if (tone == Tone.ORANGE) cs.secondaryContainer to cs.onSecondaryContainer else cs.primaryContainer to cs.onPrimaryContainer
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = fg)
    }
}

/** Rounded track used in the hero, the history list and the vote bars. */
@Composable
fun Meter(fraction: Float, color: Color, track: Color, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    Box(modifier.height(height).clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
    }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, quiet: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val on = enabled && !busy
    val bg = when { quiet -> cs.surfaceVariant; on || busy -> cs.primary; else -> cs.surfaceContainerHighest }
    val fg = when { quiet -> cs.onSurface; on || busy -> cs.onPrimary; else -> cs.onSurfaceVariant }
    Box(
        modifier.heightIn(min = 54.dp).clip(CircleShape).background(bg).clickable(enabled = on, role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp).semantics { contentDescription = "Working" }, color = fg, strokeWidth = 2.5.dp)
        else Text(text, style = MaterialTheme.typography.titleMedium, color = fg, textAlign = TextAlign.Center)
    }
}

/** Joined pill options, one selected. */
@Composable
fun <T> Segments(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier, icon: ((T) -> ImageVector)? = null) {
    val cs = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().clip(CircleShape).background(cs.surfaceVariant).padding(4.dp)) {
        options.forEach { o ->
            val on = o == selected
            val fg = if (on) cs.onPrimary else cs.onSurfaceVariant
            Row(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(CircleShape).background(if (on) cs.primary else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(o) }.semantics { this.selected = on }.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                icon?.let { Icon(it(o), contentDescription = null, tint = fg, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
                Text(label(o), style = MaterialTheme.typography.labelLarge, color = fg, textAlign = TextAlign.Center)
            }
        }
    }
}

data class NavItem(val icon: ImageVector, val label: String, val selected: Boolean, val badge: Int = 0, val onClick: () -> Unit)

/** Floating bar; the current tab grows into a labelled pill. */
@Composable
fun NavBar(items: List<NavItem>) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(cs.background).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp)
            .clip(CircleShape).background(cs.surfaceVariant).padding(6.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) { items.forEach { NavButton(it) } }
}

@Composable
private fun RowScope.NavButton(i: NavItem) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.then(if (i.selected) Modifier.weight(1.6f) else Modifier.weight(1f)).height(50.dp).clip(CircleShape)
            .background(if (i.selected) cs.primary else Color.Transparent).clickable(role = Role.Tab, onClick = i.onClick)
            .semantics(mergeDescendants = true) { selected = i.selected; contentDescription = i.label + if (i.badge > 0) ", ${i.badge} waiting" else "" }
            .animateContentSize(),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Icon(i.icon, contentDescription = null, tint = if (i.selected) cs.onPrimary else cs.onSurfaceVariant, modifier = Modifier.size(22.dp))
            if (i.badge > 0 && !i.selected) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(cs.secondary))
        }
        if (i.selected) { Spacer(Modifier.width(8.dp)); Text(i.label, style = MaterialTheme.typography.labelLarge, color = cs.onPrimary, maxLines = 1) }
    }
}

/** Poll-style option: the bar behind shows the share, the text says the count. All options look alike, so none is nudged. */
@Composable
fun PollBar(label: String, votes: Int, total: Int, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val share = if (total == 0) 0f else votes.toFloat() / total
    Box(
        Modifier.fillMaxWidth().height(52.dp).clip(shape).background(cs.background)
            .border(1.5.dp, cs.outline, shape).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth(share).fillMaxHeight().background(cs.secondaryContainer))
        Row(Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(if (votes == 1) "1 person" else "$votes people", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
fun SectionTitle(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
        action?.let { TextButton(onClick = onAction) { Text(it) } }
    }
}

@Composable
fun Message(icon: ImageVector, title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        action?.let { Spacer(Modifier.height(8.dp)); BigButton(it, onAction) }
    }
}

/** Loading and failure look the same everywhere. */
@Composable
fun <T> Loaded(load: Load<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) = when (load) {
    Load.Loading -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.semantics { contentDescription = "Loading" }) }
    is Load.Failed -> Message(AppIcons.Bolt, "Couldn't load this", load.message, "Try again", onRetry)
    is Load.Ready -> content(load.value)
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, onHero: Boolean = false) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = if (onHero) LocalContentColor.current.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant)
