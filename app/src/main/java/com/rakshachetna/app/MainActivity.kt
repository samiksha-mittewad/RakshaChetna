package com.rakshachetna.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rakshachetna.app.domain.model.Appearance
import com.rakshachetna.app.ui.AccountViewModel
import com.rakshachetna.app.ui.IncidentViewModel
import com.rakshachetna.app.ui.SafetyViewModel
import com.rakshachetna.app.ui.navigation.SafetyNavigation
import com.rakshachetna.app.ui.theme.RakshaChetnaTheme

class MainActivity : ComponentActivity() {
    private val safety by lazy { ViewModelProvider(this)[SafetyViewModel::class.java] }
    private val account by lazy { ViewModelProvider(this)[AccountViewModel::class.java] }
    private val incidents by lazy { ViewModelProvider(this)[IncidentViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        incidents.bind(account.state)
        if (savedInstanceState == null) acceptAuthLink(intent)
        setContent {
            val appearance by safety.appearance.collectAsStateWithLifecycle()
            val dark = when (appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            RakshaChetnaTheme(dark) { SafetyNavigation(safety, account, incidents) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        acceptAuthLink(intent)
    }

    private fun acceptAuthLink(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        if (!uri.isHierarchical || uri.scheme != "com.rakshachetna.app" ||
            uri.encodedAuthority != "auth"
        ) return
        val kind = when (uri.encodedPath) {
            "/confirm" -> "confirm"
            "/recovery" -> "recovery"
            else -> return
        }
        val code = uri.takeIf { it.fragment == null }?.getQueryParameters("code")?.singleOrNull()
            ?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,256}")) }
        setIntent(Intent(Intent.ACTION_MAIN))
        account.acceptLink(kind, code)
    }

}
