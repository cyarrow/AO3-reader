package io.github.cyarrow.ao3reader

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.cyarrow.ao3reader.account.AccountManager
import io.github.cyarrow.ao3reader.ao3.SearchQuery
import io.github.cyarrow.ao3reader.ao3.parseWorkId
import io.github.cyarrow.ao3reader.data.AppThemeMode
import io.github.cyarrow.ao3reader.data.ReaderSettings
import io.github.cyarrow.ao3reader.ui.account.LoginScreen
import io.github.cyarrow.ao3reader.ui.account.UserListScreen
import io.github.cyarrow.ao3reader.ui.fonts.FontsScreen
import io.github.cyarrow.ao3reader.ui.home.HomeScreen
import io.github.cyarrow.ao3reader.ui.motion.Motion
import io.github.cyarrow.ao3reader.ui.reader.ReaderScreen
import io.github.cyarrow.ao3reader.ui.search.SearchScreen
import io.github.cyarrow.ao3reader.ui.settings.AppearanceSettings
import io.github.cyarrow.ao3reader.ui.settings.SettingsScreen
import io.github.cyarrow.ao3reader.ui.shelf.ShelfScreen
import io.github.cyarrow.ao3reader.ui.theme.AO3ReaderTheme
import io.github.cyarrow.ao3reader.ui.translate.GlossariesScreen
import io.github.cyarrow.ao3reader.ui.translate.TranslateLabScreen
import io.github.cyarrow.ao3reader.ui.translate.TranslationSettings
import io.github.cyarrow.ao3reader.ui.update.UpdateDialog
import io.github.cyarrow.ao3reader.ui.work.WorkScreen
import io.github.cyarrow.ao3reader.update.UpdateInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {
    /** Set by the reader to turn pages with the volume keys. */
    var keyHandler: ((KeyEvent) -> Boolean)? = null

    /** Work ids from AO3 links opened with this app. */
    private val incomingWork = MutableStateFlow<Long?>(null)

    @SuppressLint("RestrictedApi") // Lint false positive: this is Activity.dispatchKeyEvent.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        keyHandler?.invoke(event) == true || super.dispatchKeyEvent(event)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val text = intent?.dataString ?: intent?.getStringExtra(Intent.EXTRA_TEXT) ?: return
        parseWorkId(text)?.let { incomingWork.value = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as AO3ReaderApp).container
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            val appearance by container.readerPrefs.settings.collectAsState(initial = ReaderSettings())
            val dark = when (appearance.appThemeMode) {
                AppThemeMode.System -> isSystemInDarkTheme()
                AppThemeMode.Light -> false
                AppThemeMode.Dark -> true
            }
            AO3ReaderTheme(darkTheme = dark, accent = appearance.appAccent, dynamicColor = appearance.dynamicColor) {
                val nav = rememberNavController()
                var pendingUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
                var autoChecked by rememberSaveable { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    if (!autoChecked && container.settings.autoCheckUpdates.first()) {
                        autoChecked = true
                        container.updateManager.autoCheck()?.let { pendingUpdate = it }
                    }
                }
                LaunchedEffect(Unit) { container.account.verify() }
                LaunchedEffect(Unit) {
                    incomingWork.collect { id ->
                        if (id != null) {
                            nav.navigate("work/$id")
                            incomingWork.value = null
                        }
                    }
                }

                val backStack by nav.currentBackStackEntryAsState()
                val route = backStack?.destination?.route
                val view = LocalView.current
                LaunchedEffect(dark, route) {
                    // The reader manages its own bars; everywhere else icons follow the app's light/dark choice.
                    if (route?.startsWith("reader") != true) {
                        val controller = WindowCompat.getInsetsController(window, view)
                        controller.isAppearanceLightStatusBars = !dark
                        controller.isAppearanceLightNavigationBars = !dark
                    }
                }
                val tabs = listOf(
                    Triple("home", R.string.tab_reading, Icons.AutoMirrored.Filled.MenuBook),
                    Triple("search", R.string.tab_search, Icons.Filled.Search),
                    Triple("shelf", R.string.tab_shelf, Icons.AutoMirrored.Filled.LibraryBooks),
                )
                Scaffold(
                    contentWindowInsets = WindowInsets(0),
                    bottomBar = {
                        if (route in tabs.map { it.first }) {
                            NavigationBar {
                                tabs.forEach { (r, label, icon) ->
                                    NavigationBarItem(
                                        selected = route == r,
                                        onClick = {
                                            if (route != r) nav.navigate(r) {
                                                popUpTo("home") { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = { Icon(icon, null) },
                                        label = { Text(stringResource(label)) },
                                    )
                                }
                            }
                        }
                    },
                ) { outer ->
                val tabRoutes = tabs.map { it.first }.toSet()
                fun isTab(r: String?) = r in tabRoutes
                // Tabs fade through (no direction); pushed screens slide a short distance and fade
                // (Material shared X axis). The default is a 700ms crossfade, far too slow.
                NavHost(
                    nav, startDestination = "home",
                    modifier = Modifier.padding(outer).consumeWindowInsets(outer),
                    enterTransition = {
                        if (isTab(initialState.destination.route) && isTab(targetState.destination.route))
                            fadeIn(Motion.enter(Motion.Standard))
                        else fadeIn(Motion.enter(Motion.Standard)) + slideInHorizontally(Motion.enter(Motion.Standard)) { it / 10 }
                    },
                    exitTransition = {
                        if (isTab(initialState.destination.route) && isTab(targetState.destination.route))
                            fadeOut(Motion.exit(Motion.Fast))
                        else fadeOut(Motion.exit(Motion.Fast)) + slideOutHorizontally(Motion.enter(Motion.Standard)) { -it / 20 }
                    },
                    popEnterTransition = {
                        fadeIn(Motion.enter(Motion.Standard)) + slideInHorizontally(Motion.enter(Motion.Standard)) { -it / 20 }
                    },
                    popExitTransition = {
                        fadeOut(Motion.exit(Motion.Fast)) + slideOutHorizontally(Motion.enter(Motion.Standard)) { it / 10 }
                    },
                ) {
                    composable("home") {
                        val user by container.account.user.collectAsState()
                        HomeScreen(
                            user = user,
                            onOpenList = { nav.navigate("list/${it.name}") },
                            library = container.library,
                            onOpenSettings = { nav.navigate("settings") },
                            onOpenSearch = {
                                nav.navigate("search") { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true }
                            },
                            onOpenWork = { nav.navigate("work/$it") },
                            onRead = { nav.navigate("reader/$it") },
                            onSearchFandom = { fandom ->
                                container.pendingSearch = SearchQuery(
                                    fandoms = fandom, sort = SearchQuery.Sort.Updated,
                                )
                                nav.navigate("search") { popUpTo("home"); launchSingleTop = true }
                            },
                        )
                    }
                    composable("search") {
                        SearchScreen(container, onBack = null, onOpenWork = { nav.navigate("work/$it") })
                    }
                    composable("shelf") {
                        ShelfScreen(container, onRead = { nav.navigate("reader/$it") }, onOpenWork = { nav.navigate("work/$it") })
                    }
                    composable("work/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                        val id = entry.arguments!!.getLong("id")
                        WorkScreen(container, id, onBack = { nav.popBackStack() }, onRead = { chapter ->
                            if (chapter != null) {
                                container.library.update(id) { e -> e?.copy(chapterIndex = chapter, blockIndex = 0, charOffset = 0, finished = false) }
                            }
                            nav.navigate("reader/$id")
                        }, onSearch = { q ->
                            container.pendingSearch = q
                            nav.navigate("search") { popUpTo("home"); launchSingleTop = true }
                        })
                    }
                    composable("reader/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                        val id = entry.arguments!!.getLong("id")
                        ReaderScreen(container, id, onBack = { nav.popBackStack() }, onOpenFonts = { nav.navigate("fonts") })
                    }
                    composable("login") {
                        LoginScreen(container, onBack = { nav.popBackStack() }, onLoggedIn = { nav.popBackStack() })
                    }
                    composable("list/{kind}") { entry ->
                        val kind = AccountManager.ListKind.valueOf(entry.arguments!!.getString("kind")!!)
                        UserListScreen(container, kind, onBack = { nav.popBackStack() }, onOpenWork = { nav.navigate("work/$it") })
                    }
                    composable("glossaries") {
                        GlossariesScreen(container, onBack = { nav.popBackStack() })
                    }
                    composable("translate-lab") {
                        TranslateLabScreen(container, onBack = { nav.popBackStack() })
                    }
                    composable("fonts") {
                        FontsScreen(container, onBack = { nav.popBackStack() })
                    }
                    composable("settings") {
                        SettingsScreen(
                            settings = container.settings,
                            updateManager = container.updateManager,
                            onUpdateFound = { pendingUpdate = it },
                            onBack = { nav.popBackStack() },
                            account = container.account,
                            onLogin = { nav.navigate("login") },
                            onFonts = { nav.navigate("fonts") },
                            appearanceSection = {
                                AppearanceSettings(container.readerPrefs)
                            },
                            translationSection = {
                                TranslationSettings(
                                    container, onGlossaries = { nav.navigate("glossaries") }, onLab = { nav.navigate("translate-lab") },
                                )
                            },
                        )
                    }
                }

                }

                pendingUpdate?.let { info ->
                    UpdateDialog(info, container.updateManager, onDismiss = { pendingUpdate = null })
                }
            }
        }
    }
}
