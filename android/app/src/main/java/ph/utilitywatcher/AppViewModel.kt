package ph.utilitywatcher

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ph.utilitywatcher.core.Contribution
import ph.utilitywatcher.core.Kind
import ph.utilitywatcher.core.Leaderboard
import ph.utilitywatcher.core.Me
import ph.utilitywatcher.core.NewContribution
import ph.utilitywatcher.core.Status
import ph.utilitywatcher.core.Utility
import ph.utilitywatcher.core.VerifiedRate
import ph.utilitywatcher.data.ApiException

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

enum class Tab { HOME, RATES, CHECK, TOP }

sealed interface Screen {
    data object Welcome : Screen
    data class Join(val newcomer: Boolean) : Screen
    data class Main(val tab: Tab) : Screen
    data class Detail(val utilityId: String) : Screen
    data class Add(val utilityId: String?) : Screen
    data object Profile : Screen
}

/** Sign-in form progress. */
data class JoinState(val codeSentTo: String? = null, val needsName: Boolean = false, val busy: Boolean = false, val error: String? = null)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val api = (app as WatcherApp).api
    private val prefs = app.getSharedPreferences("ui", Context.MODE_PRIVATE)

    val backStack = mutableStateListOf<Screen>(if (prefs.getBoolean("welcomed", false)) Screen.Main(Tab.HOME) else Screen.Welcome)
    var me by mutableStateOf<Me?>(null); private set
    var utilities by mutableStateOf<Load<List<Utility>>>(Load.Loading); private set
    var queue by mutableStateOf<Load<List<Contribution>>>(Load.Loading); private set
    var board by mutableStateOf<Load<Leaderboard>>(Load.Loading); private set
    var boardAllTime by mutableStateOf(false); private set
    var mine by mutableStateOf<Load<List<Contribution>>>(Load.Loading); private set
    val history = mutableStateMapOf<String, Load<List<VerifiedRate>>>()
    var join by mutableStateOf(JoinState()); private set
    var busy by mutableStateOf(false); private set
    var formError by mutableStateOf<String?>(null); private set
    /** One-line result shown as a snackbar. */
    var notice by mutableStateOf<String?>(null)
    var favorites by mutableStateOf(Kind.entries.mapNotNull { k -> prefs.getString("fav_$k", null)?.let { k to it } }.toMap()); private set
    /** Where to go after signing in, when an action asked for an account. */
    private var afterJoin: Screen? = null
    private var refreshing: Job? = null
    private var boardJob: Job? = null

    // --- Navigation ---
    fun open(s: Screen) {
        formError = null
        if (s is Screen.Join) join = JoinState()
        if ((s is Screen.Add || s is Screen.Profile) && me == null) { afterJoin = s; open(Screen.Join(newcomer = true)); return }
        backStack.add(s)
        when (s) {
            is Screen.Detail -> loadHistory(s.utilityId)
            Screen.Profile -> loadMine()
            else -> Unit
        }
    }

    fun back() {
        if (backStack.last() is Screen.Join) afterJoin = null
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    fun tab(t: Tab) {
        prefs.edit().putBoolean("welcomed", true).apply()
        backStack.clear()
        backStack.add(Screen.Main(t))
        when (t) {
            Tab.CHECK -> loadQueue()
            Tab.TOP -> loadBoard(boardAllTime)
            else -> Unit
        }
    }

    fun setFavorite(u: Utility) {
        val on = favorites[u.kind] != u.id
        prefs.edit().apply { if (on) putString("fav_${u.kind}", u.id) else remove("fav_${u.kind}") }.apply()
        favorites = if (on) favorites + (u.kind to u.id) else favorites - u.kind
    }

    // --- Loading ---
    fun refresh() {
        if (refreshing?.isActive == true) return
        refreshing = viewModelScope.launch {
            if (utilities !is Load.Ready) api.cachedUtilities()?.let { utilities = Load.Ready(it) }
            attempt { api.utilities()?.let { utilities = Load.Ready(it) } }?.let { if (utilities !is Load.Ready) utilities = Load.Failed(it.message) }
            attempt { me = api.me() }
            loadQueue()
            loadBoard(boardAllTime)
        }
    }

    private fun reloadUtilities() = viewModelScope.launch { attempt { api.utilities()?.let { utilities = Load.Ready(it) } } }

    fun loadQueue() {
        if (me == null) { queue = Load.Ready(emptyList()); return }
        viewModelScope.launch { attempt { queue = Load.Ready(api.reviewQueue().items) }?.let { if (queue !is Load.Ready) queue = Load.Failed(it.message) } }
    }

    fun loadBoard(allTime: Boolean) {
        if (allTime != boardAllTime) board = Load.Loading
        boardAllTime = allTime
        boardJob?.cancel()
        boardJob = viewModelScope.launch { attempt { board = Load.Ready(api.leaderboard(allTime)) }?.let { if (board !is Load.Ready) board = Load.Failed(it.message) } }
    }

    fun loadMine() { viewModelScope.launch { attempt { me = api.me(); mine = Load.Ready(api.myContributions()) }?.let { if (mine !is Load.Ready) mine = Load.Failed(it.message) } } }

    fun loadHistory(id: String) {
        if (history[id] !is Load.Ready) history[id] = Load.Loading
        viewModelScope.launch { attempt { history[id] = Load.Ready(api.history(id)) }?.let { if (history[id] !is Load.Ready) history[id] = Load.Failed(it.message) } }
    }

    // --- Account ---
    fun sendCode(email: String) = joinStep { api.startSignIn(email); join = JoinState(codeSentTo = email) }

    fun verify(code: String, name: String?) {
        val email = join.codeSentTo ?: return
        joinStep {
            val s = api.verify(email, code, name?.trim()?.ifEmpty { null })
            me = s.me
            notice = if (s.created) "Welcome, ${s.me.displayName}! Every rate you add earns points." else "Welcome back, ${s.me.displayName}!"
            val next = afterJoin
            afterJoin = null
            tab(Tab.HOME)
            next?.let(::open)
            loadQueue()
            loadBoard(boardAllTime)
        }
    }

    fun changeEmail() { join = JoinState() }

    private fun joinStep(block: suspend () -> Unit) {
        if (join.busy) return
        join = join.copy(busy = true, error = null)
        viewModelScope.launch {
            attempt(block)?.let { join = if (it.code == "name_required") join.copy(needsName = true) else join.copy(error = it.message) }
            join = join.copy(busy = false)
        }
    }

    fun signOut() { viewModelScope.launch { api.signOut(); signedOut(); tab(Tab.HOME) } }

    fun deleteAccount() = action { api.deleteAccount(); signedOut(); notice = "Your account was deleted."; tab(Tab.HOME) }

    private fun signedOut() { me = null; mine = Load.Loading; queue = Load.Ready(emptyList()) }

    // --- Contribute ---
    fun submit(c: NewContribution) = action {
        val r = api.submit(c)
        back()
        notice = when {
            r.status == Status.VERIFIED -> "Your rate matched and is now verified. Thank you!"
            r.merged -> "Someone added the same rate, so yours counts as a confirmation. +2 points"
            else -> "+2 points. You get 10 more when others confirm it."
        }
        afterChange()
        history.remove(c.utilityId)
        if (backStack.last() == Screen.Detail(c.utilityId)) loadHistory(c.utilityId)
    }

    fun vote(c: Contribution, agrees: Boolean) = settle(c) { api.vote(c.id, agrees).status }
    fun decide(c: Contribution, verify: Boolean) = settle(c) { api.decide(c.id, verify).status }

    private fun settle(c: Contribution, call: suspend () -> Status) = action {
        val status = try {
            call()
        } catch (e: ApiException) {
            if (e.code in setOf("already_settled", "already_voted")) loadQueue() // our list was old
            throw e
        }
        (queue as? Load.Ready)?.let { q -> queue = Load.Ready(q.value.filterNot { it.id == c.id }) }
        history.remove(c.utilityId)
        notice = when (status) {
            Status.VERIFIED -> "Verified! ${c.utilityName} is up to date."
            Status.REJECTED -> "That rate was turned down."
            else -> "Thanks for checking. You earn 3 points if the community agrees."
        }
        if ((queue as? Load.Ready)?.value.isNullOrEmpty()) loadQueue()
        afterChange()
    }

    fun suggest(kind: Kind, name: String, area: String, onDone: () -> Unit) = action {
        api.suggestUtility(kind, name.trim(), area.trim())
        notice = "Thanks! A moderator will look at it."
        onDone()
    }

    private fun afterChange() {
        reloadUtilities()
        viewModelScope.launch { attempt { me = api.me() } }
        loadBoard(boardAllTime)
    }

    /** One user action at a time; problems show in the form and as a notice. */
    private fun action(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        formError = null
        viewModelScope.launch {
            attempt(block)?.let { formError = it.message; notice = it.message }
            busy = false
        }
    }

    /** Runs [block]; returns the problem instead of throwing. A dead session signs out everywhere. */
    private suspend fun attempt(block: suspend () -> Unit): ApiException? = try {
        block()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        if (e.code == "signed_out") { api.signOut(); signedOut() }
        e
    }
}
