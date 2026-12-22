@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package ph.utilitywatcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ph.utilitywatcher.Load
import ph.utilitywatcher.core.Kind
import ph.utilitywatcher.core.NewContribution
import ph.utilitywatcher.core.Periods
import ph.utilitywatcher.core.Rate
import ph.utilitywatcher.core.Rates
import ph.utilitywatcher.core.Source
import ph.utilitywatcher.core.Utility
import ph.utilitywatcher.core.UtilitySearch
import ph.utilitywatcher.core.VerifiedRate

@Composable
fun RatesScreen(
    utilities: Load<List<Utility>>, onRetry: () -> Unit, onOpen: (Utility) -> Unit, onAdd: () -> Unit,
    signedIn: Boolean, busy: Boolean, onSuggest: (Kind, String, String, () -> Unit) -> Unit, onJoin: () -> Unit,
) {
    var kind by rememberSaveable { mutableStateOf(Kind.ELECTRIC) }
    var query by rememberSaveable { mutableStateOf("") }
    var suggesting by rememberSaveable { mutableStateOf(false) }
    val all = (utilities as? Load.Ready)?.value.orEmpty()
    val found = remember(all, kind, query) { UtilitySearch.filter(all, kind, query) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageTitle("Rates", "${all.count { it.latest != null }} of ${all.size} companies have a verified rate") { AddButton(onAdd) } }
        item { Segments(Kind.entries, kind, { it.label }, { kind = it }, Modifier.padding(top = 6.dp), icon = { it.icon }) }
        item { SearchField(query, { query = it }) }
        if (utilities !is Load.Ready) item { Loaded(utilities, onRetry) {} } else {
            items(found, key = { it.id }) { UtilityRow(it) { onOpen(it) } }
            item {
                Message(
                    kind.icon, if (found.isEmpty()) "No match" else "Not on the list?", "Tell us the company and where it serves. A moderator adds it.",
                    "Suggest a company",
                ) { if (signedIn) suggesting = true else onJoin() }
            }
        }
    }
    if (suggesting) SuggestDialog(kind, query, busy, { suggesting = false }) { n, a -> onSuggest(kind, n, a) { suggesting = false } }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) = OutlinedTextField(
    query, { onQuery(it.take(40)) }, placeholder = { Text("Name, city or province") }, leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
    singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
)

@Composable
private fun SuggestDialog(kind: Kind, initial: String, busy: Boolean, onDismiss: () -> Unit, onSend: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    var area by rememberSaveable { mutableStateOf("") }
    val caps = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(if (kind == Kind.WATER) "Suggest a water company" else "Suggest an electric company") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it.take(100) }, label = { Text("Company name") }, singleLine = true, keyboardOptions = caps)
                OutlinedTextField(area, { area = it.take(100) }, label = { Text("City or town, province") }, singleLine = true, keyboardOptions = caps)
            }
        },
        confirmButton = { TextButton(onClick = { onSend(name, area) }, enabled = !busy && name.trim().length >= 4 && area.trim().length >= 3) { Text("Send") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun DetailScreen(
    u: Utility, history: Load<List<VerifiedRate>>, favorite: Boolean, onBack: () -> Unit, onRetry: () -> Unit,
    onFavorite: () -> Unit, onAdd: () -> Unit, onShare: (String) -> Unit,
) {
    var usage by rememberSaveable { mutableStateOf("") }
    val latest = u.latest
    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar(u.shortName, onBack) {
            IconButton(onClick = onFavorite) {
                Icon(if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = if (favorite) "Remove from Home" else "Keep on Home", tint = MaterialTheme.colorScheme.secondary)
            }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { UtilityHero(u) }
            if (u.pending > 0) item {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, shape = MaterialTheme.shapes.small) {
                    Text(if (u.pending == 1) "1 new rate is being checked by the community" else "${u.pending} new rates are being checked by the community",
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.fillMaxWidth().padding(14.dp))
                }
            }
            if (latest != null) {
                if (u.kind == Kind.WATER) item { WaterBrackets(latest.rate) }
                item {
                    Panel {
                        Text("Estimate my bill", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            NumberField(usage, { usage = it }, "Used this month", Modifier.weight(1f), suffix = u.kind.unit)
                            val total = Rates.number(usage)?.let { Rates.estimate(u.kind, latest.rate, it) }
                            Column(Modifier.weight(1f)) { Muted("About"); Text(total?.let(Rates::peso) ?: "₱–", style = MaterialTheme.typography.headlineMedium) }
                        }
                    }
                }
            }
            item { SectionTitle("Past rates") }
            when (history) {
                is Load.Ready -> if (history.value.isEmpty()) item { Muted("Verified months will show up here.") } else item { HistoryPanel(u.kind, history.value) }
                else -> item { Loaded(history, onRetry) {} }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (latest != null) BigButton("Share", {
                onShare("${u.name}: ${Rates.headline(latest.rate)} ${Rates.headlineUnit(u.kind)} (${Periods.label(latest.period)}). Checked by the UtilityWatcher PH community.")
            }, Modifier.weight(1f), quiet = true)
            BigButton("Add a rate", onAdd, Modifier.weight(1f))
        }
    }
}

@Composable
private fun WaterBrackets(rate: Rate) = Panel {
    Text("Price per m³", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(6.dp))
    (listOf("First 10 m³ (minimum bill)" to rate.minimum) + Rates.WATER_BRACKETS.zip(rate.tiers.orEmpty())).forEach { (label, v) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(v?.let(Rates::peso) ?: "–", style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun HistoryPanel(kind: Kind, rates: List<VerifiedRate>) = Panel {
    val max = rates.maxOf { Rates.headlineValue(it.rate) }.coerceAtLeast(0.01f)
    rates.forEachIndexed { i, r ->
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Periods.label(r.period), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(84.dp))
            Meter(Rates.headlineValue(r.rate) / max, if (i == 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surfaceContainerHighest, Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Text(Rates.headline(r.rate), style = MaterialTheme.typography.titleSmall)
        }
    }
    Muted(if (kind == Kind.WATER) "Minimum bill, first 10 m³" else "Pesos per kWh, all charges included")
}

@Composable
fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, prefix: String? = null, suffix: String? = null, error: Boolean = false) = OutlinedTextField(
    value, { v -> onChange(v.filter { it.isDigit() || it == '.' || it == ',' }.take(12)) }, label = { Text(label) }, singleLine = true, isError = error,
    prefix = prefix?.let { { Text(it) } }, suffix = suffix?.let { { Text(it) } }, shape = MaterialTheme.shapes.small, modifier = modifier,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
)

@Composable
fun AddScreen(all: List<Utility>, initial: Utility?, busy: Boolean, error: String?, onBack: () -> Unit, onSubmit: (NewContribution) -> Unit) {
    var utilityId by rememberSaveable { mutableStateOf(initial?.id) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var period by rememberSaveable { mutableStateOf(Periods.now().toString()) }
    var source by rememberSaveable { mutableStateOf(Source.BILL) }
    var total by rememberSaveable { mutableStateOf("") }
    var kwh by rememberSaveable { mutableStateOf("") }
    var minimum by rememberSaveable { mutableStateOf("") }
    var t1 by rememberSaveable { mutableStateOf("") }
    var t2 by rememberSaveable { mutableStateOf("") }
    var t3 by rememberSaveable { mutableStateOf("") }
    var t4 by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }

    val u = all.find { it.id == utilityId } ?: initial?.takeIf { it.id == utilityId }
    val perKwh = Rates.perKwh(total, kwh)
    val rate = when (u?.kind) {
        Kind.ELECTRIC -> perKwh?.let(Rates::electric)
        Kind.WATER -> Rates.water(minimum, listOf(t1, t2, t3, t4))
        null -> null
    }
    val linkOk = link.isBlank() || link.trim().startsWith("https://")

    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar("Add a rate", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Panel(onClick = { picking = true }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    KindBadge(u?.kind ?: Kind.ELECTRIC)
                    Column(Modifier.weight(1f)) { Text(u?.shortName ?: "Choose the company", style = MaterialTheme.typography.titleMedium); Muted(u?.area ?: "Electric or water") }
                    Tag(if (u == null) "Choose" else "Change", Tone.TEAL)
                }
            }
            if (u != null) {
                Dropdown("Billing month", Periods.recent(12), period, Periods::label) { period = it }
                if (u.kind == Kind.ELECTRIC) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumberField(total, { total = it }, "Total bill", Modifier.weight(1f), prefix = "₱")
                        NumberField(kwh, { kwh = it }, "Used", Modifier.weight(1f), suffix = "kWh")
                    }
                    Panel {
                        Muted("Your rate")
                        Text(perKwh?.let { Rates.peso(it) + " per kWh" } ?: "₱– per kWh", style = MaterialTheme.typography.headlineMedium)
                        Muted(if (perKwh != null && rate == null) "That doesn't look right. Check both numbers." else "Current charges only. Leave out unpaid balances and penalties.")
                    }
                } else {
                    Muted("Copy these from the rate table on your bill or the water district's page (residential, ½ inch).")
                    NumberField(minimum, { minimum = it }, "Minimum bill, first 10 m³", Modifier.fillMaxWidth(), prefix = "₱")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumberField(t1, { t1 = it }, Rates.WATER_BRACKETS[0], Modifier.weight(1f), prefix = "₱")
                        NumberField(t2, { t2 = it }, Rates.WATER_BRACKETS[1], Modifier.weight(1f), prefix = "₱")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumberField(t3, { t3 = it }, Rates.WATER_BRACKETS[2], Modifier.weight(1f), prefix = "₱")
                        NumberField(t4, { t4 = it }, Rates.WATER_BRACKETS[3], Modifier.weight(1f), prefix = "₱")
                    }
                    if (rate == null && listOf(minimum, t1, t2, t3, t4).all(String::isNotBlank)) Problem("Check the numbers. Each bracket should cost the same or more than the one before it.")
                }
                Dropdown("Where did you see it?", Source.entries, source, { it.label }) { source = it }
                if (source == Source.OFFICIAL_POST) OutlinedTextField(
                    link, { link = it.take(300) }, label = { Text("Link (optional)") }, singleLine = true, isError = !linkOk, supportingText = { Text("Helps others check it. Starts with https://") },
                    shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                )
            }
            Problem(error)
        }
        BigButton(
            "Share with the community", {
                if (u != null && rate != null) onSubmit(NewContribution(u.id, period, rate, source, link.trim().takeIf { source == Source.OFFICIAL_POST && it.isNotEmpty() }))
            },
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), enabled = rate != null && linkOk, busy = busy,
        )
    }
    if (picking) UtilityPicker(all, u?.kind ?: Kind.ELECTRIC, { picking = false }) { utilityId = it.id; picking = false }
}

@Composable
private fun UtilityPicker(all: List<Utility>, start: Kind, onDismiss: () -> Unit, onPick: (Utility) -> Unit) {
    var kind by rememberSaveable { mutableStateOf(start) }
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(all, kind, query) { UtilitySearch.filter(all, kind, query) }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().imePadding()) {
                BackBar("Choose the company", onDismiss)
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Segments(Kind.entries, kind, { it.label }, { kind = it }, icon = { it.icon }) }
                    item { SearchField(query) { query = it } }
                    items(found, key = { it.id }) { UtilityRow(it) { onPick(it) } }
                    if (found.isEmpty()) item { Muted("No match. You can suggest a company from the Rates tab.") }
                }
            }
        }
    }
}

@Composable
private fun <T> Dropdown(label: String, options: List<T>, selected: T, text: (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(
            text(selected), {}, readOnly = true, label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(open, { open = false }) { options.forEach { o -> DropdownMenuItem({ Text(text(o)) }, onClick = { onSelect(o); open = false }) } }
    }
}
