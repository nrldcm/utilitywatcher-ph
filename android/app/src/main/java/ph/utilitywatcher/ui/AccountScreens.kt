package ph.utilitywatcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ph.utilitywatcher.JoinState
import ph.utilitywatcher.Load
import ph.utilitywatcher.core.Contribution
import ph.utilitywatcher.core.Kind
import ph.utilitywatcher.core.Level
import ph.utilitywatcher.core.Me
import ph.utilitywatcher.core.Periods
import ph.utilitywatcher.core.Rates

@Composable
fun WelcomeScreen(onJoin: () -> Unit, onSignIn: () -> Unit, onBrowse: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
        HeroCard(Modifier.padding(top = 12.dp)) {
            Row { Text("UtilityWatcher PH", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f)); HeroTag("Community") }
            Box(Modifier.fillMaxWidth().height(210.dp)) {
                // Homes linked by a dotted line: neighbours sharing what they pay.
                val stops = listOf(0.10f to 0.72f, 0.36f to 0.34f, 0.63f to 0.62f, 0.90f to 0.22f)
                Canvas(Modifier.fillMaxSize()) {
                    val p = stops.map { (x, y) -> Offset(x * size.width, y * size.height) }
                    val line = Path().apply {
                        moveTo(p[0].x, p[0].y)
                        p.zipWithNext().forEach { (a, b) -> val mid = (a.x + b.x) / 2; cubicTo(mid, a.y, mid, b.y, b.x, b.y) }
                    }
                    drawPath(line, Brand.Orange, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 11.dp.toPx()))))
                }
                stops.forEachIndexed { i, (x, y) ->
                    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.BiasAlignment(x * 2 - 1, y * 2 - 1)) { KindBadge(if (i % 2 == 0) Kind.ELECTRIC else Kind.WATER, 52.dp) }
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Text("Know the real price of power and water", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(10.dp))
        Text(
            "People across the Philippines add the rates on their own bills, and neighbours check them. Anyone can join.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(28.dp))
        BigButton("Become a contributor", onJoin, Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        BigButton("Just look at rates", onBrowse, Modifier.fillMaxWidth(), quiet = true)
        TextButton(onClick = onSignIn, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("I already have an account") }
    }
}

@Composable
fun JoinScreen(newcomer: Boolean, state: JoinState, onBack: () -> Unit, onSend: (String) -> Unit, onVerify: (String, String?) -> Unit, onChangeEmail: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable(state.codeSentTo) { mutableStateOf("") }
    val askName = newcomer || state.needsName
    val nameOk = !askName || name.trim().length in 2..30
    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar(if (newcomer) "Become a contributor" else "Sign in", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (askName) {
                OutlinedTextField(
                    name, { name = it.take(30) }, label = { Text("Display name") }, supportingText = { Text("Everyone can see this in Top contributors. A nickname is fine.") },
                    singleLine = true, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
            }
            if (state.codeSentTo == null) {
                OutlinedTextField(
                    email, { email = it.trim().take(254) }, label = { Text("Email") }, supportingText = { Text("We send a 6-digit code. No password to remember. Your email is never shown.") },
                    singleLine = true, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
                )
                Problem(state.error)
                BigButton("Send me a code", { onSend(email) }, Modifier.fillMaxWidth(), enabled = nameOk && Regex(".+@.+\\..+").matches(email), busy = state.busy)
            } else {
                Panel { Text("We sent a code to ${state.codeSentTo}", style = MaterialTheme.typography.titleSmall); Muted("It works for 10 minutes. Check your spam folder too.") }
                OutlinedTextField(
                    code, { v -> code = v.filter { it in '0'..'9' }.take(6) }, label = { Text("6-digit code") }, singleLine = true, shape = MaterialTheme.shapes.small,
                    textStyle = MaterialTheme.typography.headlineMedium, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                if (state.needsName && !newcomer) Text("You're new here. Choose a display name above.", style = MaterialTheme.typography.bodyMedium)
                Problem(state.error)
                BigButton(if (askName) "Start contributing" else "Sign in", { onVerify(code, name.takeIf { askName }) }, Modifier.fillMaxWidth(), enabled = nameOk && code.length == 6, busy = state.busy)
                TextButton(onClick = onChangeEmail, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Use a different email or get a new code") }
            }
        }
    }
}

@Composable
fun Problem(text: String?) { text?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) } }

@Composable
fun ProfileScreen(me: Me, mine: Load<List<Contribution>>, busy: Boolean, onBack: () -> Unit, onRetry: () -> Unit, onSignOut: () -> Unit, onDelete: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        BackBar("My contributions", onBack)
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { PointsHero(me) }
            item { SectionTitle("Rates I added") }
            when (mine) {
                is Load.Ready -> {
                    if (mine.value.isEmpty()) item { Message(Icons.Filled.Add, "Nothing here yet", "Add the rate from your latest bill to earn your first points.") }
                    items(mine.value, key = { it.id }) { ContributionRow(it) }
                }
                else -> item { Loaded(mine, onRetry) {} }
            }
            item {
                Spacer(Modifier.height(16.dp))
                BigButton("Sign out", onSignOut, Modifier.fillMaxWidth(), quiet = true)
                TextButton(onClick = { confirm = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) { Text("Delete my account", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("Delete your account?") },
        text = { Text("Your name, email and points are removed for good. The rates you added stay, without your name.") },
        confirmButton = { TextButton(onClick = { confirm = false; onDelete() }) { Text("Delete account", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep it") } },
    )
}

@Composable
private fun PointsHero(me: Me) {
    val level = Level.of(me.points)
    HeroCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Muted(me.displayName, onHero = true)
                Text("${me.points} points", style = MaterialTheme.typography.headlineLarge)
            }
            HeroTag(level.label)
        }
        Spacer(Modifier.height(16.dp))
        Meter(level.progress(me.points), Brand.Orange, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.22f), Modifier.fillMaxWidth(), 8.dp)
        Spacer(Modifier.height(8.dp))
        Muted(level.next?.let { "${it.from - me.points} points to ${it.label}" } ?: "You reached the highest level", onHero = true)
    }
}

@Composable
private fun ContributionRow(c: Contribution) = Panel {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        KindBadge(c.kind)
        Column(Modifier.weight(1f)) {
            Text(c.utilityName, style = MaterialTheme.typography.titleSmall)
            Muted("${Periods.label(c.period)} · ${Rates.headline(c.rate)} ${Rates.headlineUnit(c.kind)}")
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusTag(c.status)
        Spacer(Modifier.weight(1f))
        Muted("${c.confirms} agree · ${c.disputes} disagree")
    }
}
