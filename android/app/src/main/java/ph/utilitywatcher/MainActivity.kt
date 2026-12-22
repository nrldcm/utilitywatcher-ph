package ph.utilitywatcher

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import ph.utilitywatcher.data.Api
import ph.utilitywatcher.data.SessionStore
import ph.utilitywatcher.ui.AppRoot
import ph.utilitywatcher.ui.WatcherTheme

class WatcherApp : Application() {
    val api by lazy { Api(this, BuildConfig.API_BASE_URL, SessionStore(this)) }
}

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { vm.refresh() } }
        setContent { WatcherTheme { AppRoot(vm) } }
    }
}
