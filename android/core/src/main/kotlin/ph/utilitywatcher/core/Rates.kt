package ph.utilitywatcher.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Money math in BigDecimal only. The server checks everything again; this gives instant feedback. */
object Rates {
    val WATER_BRACKETS = listOf("11–20 m³", "21–30 m³", "31–40 m³", "41 m³ and up")
    private val NUMBER = Regex("""\d{1,7}(\.\d{1,4})?""")
    private val TEN = BigDecimal.TEN

    fun number(text: String): BigDecimal? = text.trim().replace(",", "").takeIf(NUMBER::matches)?.toBigDecimal()

    private fun within(text: String, min: Int, max: Int): String? =
        number(text)?.takeIf { it >= min.toBigDecimal() && it <= max.toBigDecimal() }?.toPlainString()

    /** Bill total ÷ kWh used, the all-in price people really pay. */
    fun perKwh(billTotal: String, kwh: String): String? {
        val total = number(billTotal) ?: return null
        val used = number(kwh)?.takeIf { it.signum() > 0 } ?: return null
        return total.divide(used, 4, RoundingMode.HALF_UP).toPlainString()
    }

    fun electric(perKwh: String): Rate? = within(perKwh, 1, 60)?.let { Rate(perKwh = it) }

    fun water(minimum: String, tiers: List<String>): Rate? {
        val min = within(minimum, 20, 2000) ?: return null
        val t = tiers.map { within(it, 1, 500) ?: return null }
        if (t.size != 4 || t.zipWithNext().any { (a, b) -> b.toBigDecimal() < a.toBigDecimal() }) return null
        return Rate(minimum = min, tiers = t)
    }

    /** Estimated bill for [usage] kWh or m³. Null when the rate does not fit the kind. */
    fun estimate(kind: Kind, rate: Rate, usage: BigDecimal): BigDecimal? {
        val total = when (kind) {
            Kind.ELECTRIC -> usage * (rate.perKwh?.toBigDecimalOrNull() ?: return null)
            Kind.WATER -> {
                val tiers = rate.tiers?.map { it.toBigDecimalOrNull() ?: return null }?.takeIf { it.size == 4 } ?: return null
                var sum = rate.minimum?.toBigDecimalOrNull() ?: return null
                var left = (usage - TEN).max(BigDecimal.ZERO)
                tiers.forEachIndexed { i, price ->
                    val here = if (i == tiers.lastIndex) left else left.min(TEN)
                    sum += here * price
                    left -= here
                }
                sum
            }
        }
        return total.setScale(2, RoundingMode.HALF_UP)
    }

    fun peso(v: BigDecimal): String = "₱" + String.format(Locale.US, "%,.2f", v)
    fun peso(text: String): String = text.toBigDecimalOrNull()?.let { if (it.stripTrailingZeros().scale() > 2) "₱$text" else peso(it) } ?: "₱$text"

    fun headline(rate: Rate): String = peso(rate.perKwh ?: rate.minimum ?: "0")
    fun headlineUnit(kind: Kind): String = if (kind == Kind.ELECTRIC) "per kWh" else "first 10 m³"
    fun headlineValue(rate: Rate): Float = (rate.perKwh ?: rate.minimum)?.toFloatOrNull() ?: 0f
}

object Periods {
    private val LABEL = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
    fun now(): YearMonth = YearMonth.now(ZoneId.of("Asia/Manila"))
    fun recent(count: Int, from: YearMonth = now()): List<String> = (0L until count).map { from.minusMonths(it).toString() }
    fun label(period: String): String = runCatching { YearMonth.parse(period).format(LABEL) }.getOrDefault(period)
}

/** Friendly ladder on top of points. */
enum class Level(val label: String, val from: Int) {
    NEWCOMER("Newcomer", 0), HELPER("Helper", 25), WATCHER("Watcher", 100), GUARDIAN("Guardian", 300), CHAMPION("Champion", 1000);

    val next: Level? get() = entries.getOrNull(ordinal + 1)

    /** 0..1 towards [next]. */
    fun progress(points: Int): Float = next?.let { ((points - from).toFloat() / (it.from - from)).coerceIn(0f, 1f) } ?: 1f

    companion object { fun of(points: Int): Level = entries.last { points >= it.from || it == NEWCOMER } }
}

object UtilitySearch {
    fun filter(all: List<Utility>, kind: Kind, query: String): List<Utility> {
        val terms = fold(query).split(' ').filter(String::isNotEmpty)
        return all.asSequence().filter { it.kind == kind }
            .filter { u -> val hay = fold("${u.code.orEmpty()} ${u.name} ${u.region} ${u.area}"); terms.all(hay::contains) }
            .sortedWith(compareBy({ u -> terms.isNotEmpty() && !fold(u.shortName).startsWith(terms.first()) }, { it.latest == null }))
            .toList()
    }

    private fun fold(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
}
