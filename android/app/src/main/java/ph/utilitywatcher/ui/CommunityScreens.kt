package ph.utilitywatcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ph.utilitywatcher.Load
import ph.utilitywatcher.core.Contribution
import ph.utilitywatcher.core.Leader
import ph.utilitywatcher.core.Leaderboard
import ph.utilitywatcher.core.Me
import ph.utilitywatcher.core.Periods
import ph.utilitywatcher.core.Rates

@Composable
fun CheckScreen(
    me: Me?, queue: Load<List<Contribution>>, busy: Boolean, onRetry: () -> Unit, onVote: (Contribution, Boolean) -> Unit,
    onDecide: (Contribution, Boolean) -> Unit, onJoin: () -> Unit, onAdd: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PageTitle("Check", "Compare with your own bill, then vote") { AddButton(onAdd) } }
        if (me == null) item { Message(Icons.Filled.CheckCircle, "Help keep rates honest", "Contributors confirm each other's rates and earn points.", "Become a contributor", onJoin) }
        else when (queue) {
            is Load.Ready -> {
                if (queue.value.isEmpty()) item { Message(Icons.Filled.CheckCircle, "All caught up", "Nothing to check right now. Adding a rate gives your neighbours something to check.", "Add a rate", onAdd) }
                items(queue.value, key = { it.id }) { CheckCard(it, me.isModerator, busy, onVote, onDecide) }
            }
            else -> item { Loaded(queue, onRetry) {} }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun CheckCard(c: Contribution, moderator: Boolean, busy: Boolean, onVote: (Contribution, Boolean) -> Unit, onDecide: (Contribution, Boolean) -> Unit) = Panel {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        KindBadge(c.kind)
        Column(Modifier.weight(1f)) { Text(c.utilityName, style = MaterialTheme.typography.titleSmall); Muted("${Periods.label(c.period)} · added by ${c.by}") }
    }
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.Bottom) {
        Text(Rates.headline(c.rate), style = MaterialTheme.typography.headlineMedium)
        Muted("  " + Rates.headlineUnit(c.kind), Modifier.padding(bottom = 4.dp))
    }
    c.rate.tiers?.let { t -> Rates.WATER_BRACKETS.zip(t).forEach { (label, v) -> Row(Modifier.fillMaxWidth()) { Muted(label, Modifier.weight(1f)); Text(Rates.peso(v), style = MaterialTheme.typography.labelLarge) } } }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Tag("From: ${c.source.label}", Tone.TEAL); if (c.needsReview) Tag("Unusual value", Tone.ORANGE) }
    c.sourceUrl?.let { Muted(it, Modifier.padding(top = 8.dp)) } // shown, never opened: anyone can type a link
    Spacer(Modifier.height(14.dp))
    Text("Is this the right rate?", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    val total = c.confirms + c.disputes
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PollBar("Yes, it matches", c.confirms, total, enabled = !busy) { onVote(c, true) }
        PollBar("No, it's different", c.disputes, total, enabled = !busy) { onVote(c, false) }
    }
    if (moderator) Row(Modifier.padding(top = 6.dp)) {
        TextButton(onClick = { onDecide(c, true) }, enabled = !busy) { Text("Verify now") }
        TextButton(onClick = { onDecide(c, false) }, enabled = !busy) { Text("Turn down", color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun TopScreen(board: Load<Leaderboard>, allTime: Boolean, me: Me?, onSpan: (Boolean) -> Unit, onAdd: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { PageTitle("Top contributors", "Thank you for keeping rates open") { AddButton(onAdd) } }
        item { Segments(listOf(false, true), allTime, { if (it) "All time" else "This month" }, onSpan, Modifier.padding(vertical = 6.dp)) }
        when (board) {
            is Load.Ready -> {
                val top = board.value.top
                if (top.isEmpty()) item { Message(AppIcons.Trophy, "The top spot is open", "Add a rate to be first this month.", "Add a rate", onAdd) }
                else {
                    item { FirstPlace(top.first()) }
                    items(top.drop(1), key = { it.id }) { LeaderRow(it, it.id == me?.id) }
                    board.value.me?.takeIf { m -> top.none { it.id == m.id } }?.let { item { LeaderRow(it, true) } }
                }
                item { PointsGuide() }
            }
            else -> item { Loaded(board, { onSpan(allTime) }) {} }
        }
    }
}

@Composable
private fun FirstPlace(l: Leader) = HeroCard {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Avatar(l.name, 58.dp, Tone.ORANGE)
        Column(Modifier.weight(1f)) {
            Text(l.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Muted(verified(l), onHero = true)
        }
        HeroTag("#1")
    }
    Spacer(Modifier.height(12.dp))
    Text("${l.points} points", style = MaterialTheme.typography.headlineLarge)
}

private fun verified(l: Leader) = if (l.verified == 1) "1 verified rate" else "${l.verified} verified rates"

@Composable
private fun LeaderRow(l: Leader, mine: Boolean) {
    val cs = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (mine) cs.secondaryContainer else cs.surfaceVariant)
            .then(if (mine) Modifier.border(1.5.dp, cs.secondary, shape) else Modifier).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("${l.rank}", style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant, modifier = Modifier.width(30.dp))
        Avatar(l.name, 40.dp)
        Column(Modifier.weight(1f)) {
            Text(if (mine) "${l.name} (you)" else l.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Muted(verified(l))
        }
        Text("${l.points}", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun PointsGuide() = Panel(Modifier.padding(vertical = 12.dp)) {
    Text("How points work", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(6.dp))
    listOf("Add a rate" to "+2", "Your rate gets verified" to "+10", "Your vote was right" to "+3", "Your vote was wrong" to "−1", "Your rate is turned down" to "−5").forEach { (what, points) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            Text(what, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(points, style = MaterialTheme.typography.titleSmall)
        }
    }
}
