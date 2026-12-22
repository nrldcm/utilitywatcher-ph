package ph.utilitywatcher.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.WindowInsets
import ph.utilitywatcher.AppViewModel
import ph.utilitywatcher.Load
import ph.utilitywatcher.Screen
import ph.utilitywatcher.Tab
import ph.utilitywatcher.core.Utility

@Composable
fun AppRoot(vm: AppViewModel) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm.notice) { vm.notice?.let { snack.showSnackbar(it); vm.notice = null } }
    val current = vm.backStack.last()
    BackHandler(enabled = vm.backStack.size > 1) { vm.back() }
    BackHandler(enabled = vm.backStack.size == 1 && current is Screen.Main && current.tab != Tab.HOME) { vm.tab(Tab.HOME) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = { if (current is Screen.Main) MainNav(current.tab, (vm.queue as? Load.Ready)?.value?.size ?: 0, vm::tab) },
    ) { pad ->
        AnimatedContent(current, Modifier.padding(pad), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { s -> ScreenContent(vm, s) }
    }
}

@Composable
fun MainNav(tab: Tab, waiting: Int, onTab: (Tab) -> Unit) = NavBar(
    listOf(
        NavItem(Icons.Filled.Home, "Home", tab == Tab.HOME) { onTab(Tab.HOME) },
        NavItem(AppIcons.Chart, "Rates", tab == Tab.RATES) { onTab(Tab.RATES) },
        NavItem(Icons.Filled.CheckCircle, "Check", tab == Tab.CHECK, badge = waiting) { onTab(Tab.CHECK) },
        NavItem(AppIcons.Trophy, "Top", tab == Tab.TOP) { onTab(Tab.TOP) },
    ),
)

@Composable
private fun ScreenContent(vm: AppViewModel, s: Screen) {
    val all = (vm.utilities as? Load.Ready)?.value.orEmpty()
    fun find(id: String?): Utility? = all.find { it.id == id }
    when (s) {
        Screen.Welcome -> WelcomeScreen(onJoin = { vm.open(Screen.Join(true)) }, onSignIn = { vm.open(Screen.Join(false)) }, onBrowse = { vm.tab(Tab.HOME) })
        is Screen.Join -> JoinScreen(s.newcomer, vm.join, vm::back, vm::sendCode, vm::verify, vm::changeEmail)
        is Screen.Main -> when (s.tab) {
            Tab.HOME -> HomeScreen(
                vm.me, vm.utilities, vm.favorites.values.mapNotNull(::find), (vm.queue as? Load.Ready)?.value?.size ?: 0, vm.board,
                onRetry = vm::refresh, onOpen = { vm.open(Screen.Detail(it.id)) }, onAdd = { vm.open(Screen.Add(it?.id)) },
                onProfile = { vm.open(Screen.Profile) }, onTab = vm::tab,
            )
            Tab.RATES -> RatesScreen(vm.utilities, vm::refresh, { vm.open(Screen.Detail(it.id)) }, { vm.open(Screen.Add(null)) }, vm.me != null, vm.busy, vm::suggest) { vm.open(Screen.Join(true)) }
            Tab.CHECK -> CheckScreen(vm.me, vm.queue, vm.busy, vm::loadQueue, vm::vote, vm::decide, onJoin = { vm.open(Screen.Join(true)) }, onAdd = { vm.open(Screen.Add(null)) })
            Tab.TOP -> TopScreen(vm.board, vm.boardAllTime, vm.me, vm::loadBoard) { vm.open(Screen.Add(null)) }
        }
        is Screen.Detail -> find(s.utilityId)?.let { u ->
            val context = LocalContext.current
            DetailScreen(
                u, vm.history[u.id] ?: Load.Loading, vm.favorites[u.kind] == u.id, vm::back, { vm.loadHistory(u.id) }, { vm.setFavorite(u) }, { vm.open(Screen.Add(u.id)) },
                onShare = { text -> context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) },
            )
        }
        is Screen.Add -> AddScreen(all, find(s.utilityId), vm.busy, vm.formError, vm::back, vm::submit)
        Screen.Profile -> vm.me?.let { ProfileScreen(it, vm.mine, vm.busy, vm::back, vm::loadMine, vm::signOut, vm::deleteAccount) }
    }
}
