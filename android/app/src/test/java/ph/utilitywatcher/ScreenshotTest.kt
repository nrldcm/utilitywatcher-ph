package ph.utilitywatcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ph.utilitywatcher.core.Contribution
import ph.utilitywatcher.core.Kind
import ph.utilitywatcher.core.Leader
import ph.utilitywatcher.core.Leaderboard
import ph.utilitywatcher.core.Me
import ph.utilitywatcher.core.Periods
import ph.utilitywatcher.core.Rate
import ph.utilitywatcher.core.Source
import ph.utilitywatcher.core.Status
import ph.utilitywatcher.core.Utility
import ph.utilitywatcher.core.VerifiedRate
import ph.utilitywatcher.ui.AddScreen
import ph.utilitywatcher.ui.CheckScreen
import ph.utilitywatcher.ui.DetailScreen
import ph.utilitywatcher.ui.HomeScreen
import ph.utilitywatcher.ui.JoinScreen
import ph.utilitywatcher.ui.MainNav
import ph.utilitywatcher.ui.ProfileScreen
import ph.utilitywatcher.ui.RatesScreen
import ph.utilitywatcher.ui.TopScreen
import ph.utilitywatcher.ui.WatcherTheme
import ph.utilitywatcher.ui.WelcomeScreen

/** Renders every screen on the JVM with made-up data. Output: app/build/screenshots. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi", application = android.app.Application::class)
class ScreenshotTest {
    private fun shot(name: String, tab: Tab? = null, dark: Boolean = false, content: @Composable () -> Unit) = captureRoboImage("build/screenshots/$name.png") {
        WatcherTheme(dark) { Surface { Column { Box(Modifier.weight(1f)) { content() }; tab?.let { MainNav(it, 3) {} } } } }
    }

    private val months = Periods.recent(6)
    private val waterRate = Rate(minimum = "230.00", tiers = listOf("25.00", "27.00", "30.00", "34.50"))
    private val daneco = Utility("daneco", Kind.ELECTRIC, "DANECO", "Davao del Norte Electric Cooperative", "Region XI", "Davao del Norte", VerifiedRate(months[1], Rate(perKwh = "13.48"), 4), 1)
    private val tagum = Utility("tagum-water-district", Kind.WATER, null, "Tagum Water District", "Region XI", "Tagum City, Davao del Norte", VerifiedRate(months[0], waterRate, 3))
    private val beneco = Utility("beneco", Kind.ELECTRIC, "BENECO", "Benguet Electric Cooperative", "CAR", "Benguet, Baguio City")
    private val all = listOf(daneco, tagum, beneco)
    private val me = Me(7, "Sample User", "contributor", 64)
    private fun item(id: Long, u: Utility, rate: Rate, status: Status = Status.PENDING, odd: Boolean = false) =
        Contribution(id, u.id, u.name, u.kind, months[0], rate, Source.BILL, null, status, odd, 1, if (odd) 1 else 0, "Ana")
    private val queue = Load.Ready(listOf(item(1, daneco, Rate(perKwh = "13.62")), item(2, tagum, waterRate, odd = true)))
    private val board = Leaderboard(listOf(Leader(1, 1, "Ana", 148, 11), Leader(2, 2, "Ben", 96, 7), Leader(3, 7, "Sample User", 64, 4), Leader(4, 4, "Dee", 31, 2)), Leader(3, 7, "Sample User", 64, 4))

    @Composable private fun home() = HomeScreen(me, Load.Ready(all), listOf(daneco, tagum), 3, Load.Ready(board), {}, {}, {}, {}, {})

    @Test fun welcome() = shot("01_welcome") { WelcomeScreen({}, {}, {}) }
    @Test fun join() = shot("02_join") { JoinScreen(true, JoinState(), {}, {}, { _, _ -> }, {}) }
    @Test fun code() = shot("03_code") { JoinScreen(true, JoinState("sample@example.com", error = "That code is wrong or has expired."), {}, {}, { _, _ -> }, {}) }
    @Test fun homeLight() = shot("04_home", Tab.HOME) { home() }
    @Test fun homeDark() = shot("05_home_dark", Tab.HOME, dark = true) { home() }
    @Test fun homeGuest() = shot("06_home_guest", Tab.HOME) { HomeScreen(null, Load.Ready(all.map { it.copy(latest = null) }), emptyList(), 0, Load.Loading, {}, {}, {}, {}, {}) }
    @Test fun rates() = shot("07_rates", Tab.RATES) { RatesScreen(Load.Ready(all), {}, {}, {}, true, false, { _, _, _, _ -> }, {}) }
    @Test fun detail() = shot("08_detail") { DetailScreen(tagum, Load.Ready(months.mapIndexed { i, m -> VerifiedRate(m, waterRate.copy(minimum = "${230 - i * 6}.00"), 3) }), true, {}, {}, {}, {}, {}) }
    @Test fun addElectric() = shot("09_add_electric") { AddScreen(all, daneco, false, null, {}, {}) }
    @Test fun addWater() = shot("10_add_water") { AddScreen(all, tagum, false, null, {}, {}) }
    @Test fun check() = shot("11_check", Tab.CHECK) { CheckScreen(me, queue, false, {}, { _, _ -> }, { _, _ -> }, {}, {}) }
    @Test fun top() = shot("12_top", Tab.TOP) { TopScreen(Load.Ready(board), false, me, {}, {}) }
    @Test fun profile() = shot("13_profile") { ProfileScreen(me, Load.Ready(listOf(item(1, daneco, Rate(perKwh = "13.62")), item(2, tagum, waterRate, Status.VERIFIED))), false, {}, {}, {}, {}) }
    @Test fun offline() = shot("14_offline", Tab.HOME, dark = true) { HomeScreen(null, Load.Failed("Can't reach UtilityWatcher. Check your connection and try again."), emptyList(), 0, Load.Loading, {}, {}, {}, {}, {}) }
}
