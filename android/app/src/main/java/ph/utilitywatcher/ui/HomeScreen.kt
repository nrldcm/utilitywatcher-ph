package ph.utilitywatcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ph.utilitywatcher.Load
import ph.utilitywatcher.Tab
import ph.utilitywatcher.core.Leaderboard
import ph.utilitywatcher.core.Me
import ph.utilitywatcher.core.Periods
import ph.utilitywatcher.core.Rates
import ph.utilitywatcher.core.Utility

@Composable
fun HomeScreen(
    me: Me?, utilities: Load<List<Utility>>, favorites: List<Utility>, waiting: Int, board: Load<Leaderboard>,
    onRetry: () -> Unit, onOpen: (Utility) -> Unit, onAdd: (Utility?) -> Unit, onProfile: () -> Unit, onTab: (Tab) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clip(CircleShape).clickable(role = Role.Button, onClick = onProfile).semantics { contentDescription = "My profile" },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Avatar(me?.displayName ?: "?", 48.dp, Tone.ORANGE)
                    Column { Muted("Watching with the community"); Text(me?.displayName ?: "Become a contributor", style = MaterialTheme.typography.titleMedium) }
                }
                AddButton { onAdd(favorites.firstOrNull()) }
            }
        }
        if (utilities !is Load.Ready) item { Loaded(utilities, onRetry) {} } else {
            if (favorites.isEmpty()) item {
                HeroCard {
                    Text("Whose bill do you pay?", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(6.dp))
                    Text("Pick your electric and water company and keep their rates here.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.clip(CircleShape).clickable(role = Role.Button) { onTab(Tab.RATES) }) { HeroTag("Choose my company") }
                }
            }
            favorites.sortedBy { it.kind }.forEach { u -> item(key = u.id) { UtilityHero(u) { onOpen(u) } } }
            item {
                val rank = (board as? Load.Ready)?.value?.me?.rank
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Stat("My points", "${me?.points ?: 0}", "All time", Modifier.weight(1f))
                    Stat("To check", if (waiting >= 20) "20+" else "$waiting", if (waiting > 0) "Needs you" else "All done", Modifier.weight(1f), hot = waiting > 0) { onTab(Tab.CHECK) }
                    Stat("My rank", rank?.let { "#$it" } ?: "–", "This month", Modifier.weight(1f)) { onTab(Tab.TOP) }
                }
            }
            val now = Periods.now().toString()
            val missing = favorites.filter { it.latest?.period != now }
            val fresh = utilities.value.filter { it.latest != null }.sortedByDescending { it.latest?.period }.take(5)
            if (missing.isNotEmpty() || waiting > 0) {
                item { SectionTitle("Next up") }
                missing.forEach { u ->
                    item(key = "add-${u.id}") {
                        TaskRow(u, "Add the ${Periods.label(now)} rate", if (u.pending > 0) "Some rates are being checked" else "Nobody verified it yet", "+12 pts") { onAdd(u) }
                    }
                }
            }
            item { SectionTitle("Latest verified", "See all") { onTab(Tab.RATES) } }
            if (fresh.isEmpty()) item { Message(Icons.Filled.Search, "Be the first", "No rates are verified yet. Add yours and the community takes it from there.", "Add a rate") { onAdd(null) } }
            fresh.forEach { u -> item(key = "fresh-${u.id}") { UtilityRow(u) { onOpen(u) } } }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
fun UtilityHero(u: Utility, onClick: (() -> Unit)? = null) = HeroCard(onClick = onClick) {
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(u.shortName, style = MaterialTheme.typography.titleLarge)
            Muted(u.area, onHero = true)
        }
        HeroTag(u.latest?.let { Periods.label(it.period) } ?: "No rate yet")
    }
    Spacer(Modifier.height(18.dp))
    val latest = u.latest
    if (latest == null) Text("Be the first to add it from your bill.", style = MaterialTheme.typography.bodyMedium) else {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(Rates.headline(latest.rate), style = MaterialTheme.typography.displaySmall)
            Text("  " + Rates.headlineUnit(u.kind), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 5.dp))
        }
        Spacer(Modifier.height(10.dp))
        Muted(if (latest.people == 1) "Verified by a moderator" else "Verified by ${latest.people} people", onHero = true)
    }
}

@Composable
private fun Stat(label: String, value: String, note: String, modifier: Modifier, hot: Boolean = false, onClick: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    androidx.compose.material3.Surface(
        modifier.fillMaxHeight().clip(MaterialTheme.shapes.medium).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        color = if (hot) cs.secondaryContainer else cs.surfaceVariant, contentColor = if (hot) cs.onSecondaryContainer else cs.onSurface,
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(value, style = MaterialTheme.typography.titleLarge)
            Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun TaskRow(u: Utility, title: String, note: String, tag: String, onClick: () -> Unit) = Panel(onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        KindBadge(u.kind)
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleSmall); Muted("${u.shortName} · $note") }
        Tag(tag, Tone.ORANGE)
    }
}

@Composable
fun UtilityRow(u: Utility, onClick: () -> Unit) = Panel(onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        KindBadge(u.kind)
        Column(Modifier.weight(1f)) { Text(u.shortName, style = MaterialTheme.typography.titleSmall); Muted(u.area) }
        val latest = u.latest
        if (latest == null) Tag(if (u.pending > 0) "Being checked" else "No rate yet", if (u.pending > 0) Tone.ORANGE else Tone.PLAIN)
        else Column(horizontalAlignment = Alignment.End) { Text(Rates.headline(latest.rate), style = MaterialTheme.typography.titleMedium); Muted(Periods.label(latest.period)) }
    }
}
