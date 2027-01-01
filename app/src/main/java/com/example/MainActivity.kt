package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repository.ThemePreferencesStore
import com.example.security.configureAppCheck
import com.example.ui.EfisAuthenticatedApp
import com.example.ui.auth.AuthScreen
import com.example.ui.components.rememberReducedMotionEnabled
import com.example.ui.theme.EfisTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent BEFORE any UI, ViewModel, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            var isDarkTheme by remember { mutableStateOf(true) }
            val themeStore = remember { ThemePreferencesStore(applicationContext) }
            val isBudgetTurboMode by themeStore.budgetTurboMode.collectAsStateWithLifecycle(initialValue = false)
            val reducedEffects = rememberReducedMotionEnabled() || isBudgetTurboMode
            EfisTheme(darkTheme = isDarkTheme, reducedEffects = reducedEffects) {
                EfisRootNavigation(
                    onThemeChanged = { isDarkTheme = it }
                )
            }
        }
    }
}

@Composable
private fun EfisRootNavigation(onThemeChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    val isFirebaseInitialized = remember(context) {
        FirebaseApp.getApps(context).isNotEmpty()
    }

    var useLocalMode by remember { mutableStateOf(false) }

    if (!isFirebaseInitialized || useLocalMode) {
        EfisAuthenticatedApp(
            currentUserId = "local_device_user",
            userEmail = null,
            isCloudSession = false,
            onThemeChanged = onThemeChanged
        )
        return
    }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            onContinueLocal = { useLocalMode = true }
        )
    } else {
        key(user.uid) {
            EfisAuthenticatedApp(
                currentUserId = user.uid,
                userEmail = user.email,
                isCloudSession = true,
                onThemeChanged = onThemeChanged
            )
        }
    }
}
