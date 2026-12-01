package com.calora.app.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.calora.app.CaloraApp
import com.calora.app.data.db.Meal
import com.calora.app.ui.add.AddFoodScreen
import com.calora.app.ui.add.FoodDetailScreen
import com.calora.app.ui.add.ManualFoodScreen
import com.calora.app.ui.add.MyFoodsScreen
import com.calora.app.ui.auth.SignInScreen
import com.calora.app.ui.auth.SignUpScreen
import com.calora.app.ui.auth.WelcomeScreen
import com.calora.app.ui.components.CaloraSnackbarHost
import com.calora.app.ui.diary.DiaryScreen
import com.calora.app.ui.insights.InsightsScreen
import com.calora.app.ui.nav.CaloraBottomBar
import com.calora.app.ui.nav.Routes
import com.calora.app.ui.nav.Tab
import com.calora.app.ui.onboarding.OnboardingScreen
import com.calora.app.ui.profile.AiKeyScreen
import com.calora.app.ui.profile.BodyScreen
import com.calora.app.ui.profile.PremiumScreen
import com.calora.app.ui.profile.ProfileScreen
import com.calora.app.ui.profile.RecipeEditorScreen
import com.calora.app.ui.profile.RecipesScreen
import com.calora.app.ui.profile.RemindersScreen
import com.calora.app.ui.profile.TargetsScreen
import com.calora.app.ui.scan.ScanReviewScreen
import com.calora.app.ui.scan.ScanScreen
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.today.TodayScreen
import com.calora.app.ui.weight.WeightScreen
import com.calora.app.work.Reminders
import com.calora.app.work.SyncWorker
import kotlinx.coroutines.flow.first
import java.time.LocalDate

val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState> { error("no snackbar") }
val LocalUserId = staticCompositionLocalOf<String> { error("no user") }

@Composable
fun CaloraRoot(state: SessionState) {
    val snackbar = remember { SnackbarHostState() }
    Box(Modifier.fillMaxSize().background(Calora.colors.paper)) {
        CompositionLocalProvider(LocalSnackbar provides snackbar) {
            when (state) {
                SessionState.Loading -> Box(Modifier.fillMaxSize()) // covered by the system splash screen
                SessionState.SignedOut -> AuthGraph()
                is SessionState.NeedsProfile -> CompositionLocalProvider(LocalUserId provides state.userId) { ConsentGate(state.userId) { OnboardingScreen() } }
                is SessionState.Ready -> CompositionLocalProvider(LocalUserId provides state.userId) {
                    ConsentGate(state.userId) {
                        SessionEffects(state.userId)
                        MainGraph()
                    }
                }
            }
        }
        CaloraSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
    }
}

private val Int.dp get() = androidx.compose.ui.unit.Dp(this.toFloat())

/**
 * Accounts created before consent existed (or on another device) confirm it once;
 * a fresh sign-up already ticked the boxes, so its pending consent is recorded here.
 */
@Composable
private fun ConsentGate(userId: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var ok by remember(userId) {
        androidx.compose.runtime.mutableStateOf(
            com.calora.app.ui.components.LegalConsent.consumePending(context, userId) || com.calora.app.ui.components.LegalConsent.accepted(context, userId)
        )
    }
    if (ok) content() else com.calora.app.ui.auth.ConsentScreen(onAccept = { com.calora.app.ui.components.LegalConsent.accept(context, userId); ok = true })
}

/** Per-session background work: billing state, reminders, sync. */
@Composable
private fun SessionEffects(userId: String) {
    val context = LocalContext.current
    val c = (context.applicationContext as CaloraApp).container
    LaunchedEffect(userId) {
        c.premium.bind(userId)
        Reminders.schedule(context, c.settings.settings(userId).first())
        if (c.sync.canSync(userId)) {
            SyncWorker.schedulePeriodic(context)
            SyncWorker.syncSoon(context)
        }
    }
}

@Composable
private fun AuthGraph() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = Routes.WELCOME, enterTransition = { push() }, exitTransition = { fadeOut(tween(150)) }, popEnterTransition = { fadeIn(tween(200)) }, popExitTransition = { pop() }) {
        composable(Routes.WELCOME) { WelcomeScreen(onSignIn = { nav.navigate(Routes.SIGN_IN) }, onSignUp = { nav.navigate(Routes.SIGN_UP) }) }
        composable(Routes.SIGN_IN) { SignInScreen(onBack = { nav.popBackStack() }, onSwitch = { nav.navigate(Routes.SIGN_UP) { popUpTo(Routes.WELCOME) } }) }
        composable(Routes.SIGN_UP) { SignUpScreen(onBack = { nav.popBackStack() }, onSwitch = { nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.WELCOME) } }) }
    }
}

private fun push(): EnterTransition = slideInHorizontally(tween(260)) { it / 6 } + fadeIn(tween(220))
private fun pop(): ExitTransition = slideOutHorizontally(tween(220)) { it / 6 } + fadeOut(tween(180))

private fun NavBackStackEntry.date(): LocalDate =
    arguments?.getString("date")?.toLongOrNull()?.let { LocalDate.ofEpochDay(it) } ?: LocalDate.now()
private fun NavBackStackEntry.meal(): Meal? =
    arguments?.getString("meal")?.takeIf { it.isNotBlank() }?.let { runCatching { Meal.valueOf(it) }.getOrNull() }
private fun NavBackStackEntry.str(name: String): String? = arguments?.getString(name)?.takeIf { it.isNotBlank() }

private val optional = listOf("date", "meal", "grams", "barcode", "foodId", "mode", "uri").map {
    navArgument(it) { type = NavType.StringType; nullable = true; defaultValue = null }
}

fun NavHostController.switchTab(tab: Tab) {
    val route = if (tab == Tab.SCAN) Routes.scan() else tab.route
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = tab != Tab.SCAN
    }
}

@Composable
private fun MainGraph() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tab = Tab.entries.firstOrNull { it.route == route }
    val showBar = tab != null && tab != Tab.SCAN

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            NavHost(
                nav, startDestination = Routes.TODAY,
                enterTransition = { if (targetState.destination.route in Tab.entries.map { it.route }) fadeIn(tween(180)) else push() },
                exitTransition = { fadeOut(tween(150)) },
                popEnterTransition = { fadeIn(tween(200)) },
                popExitTransition = { if (initialState.destination.route in Tab.entries.map { it.route }) fadeOut(tween(150)) else pop() },
            ) {
                composable(Routes.TODAY) { TodayScreen(nav) }
                composable(Routes.DIARY) { DiaryScreen(nav) }
                composable(Routes.SCAN, arguments = optional) { e -> ScanScreen(nav, e.date(), e.meal(), e.str("mode") ?: "photo") }
                composable(Routes.INSIGHTS) { InsightsScreen(nav) }
                composable(Routes.PROFILE) { ProfileScreen(nav) }

                composable(Routes.ADD, arguments = optional) { e -> AddFoodScreen(nav, e.date(), e.meal()) }
                composable(Routes.FOOD, arguments = optional + navArgument("foodId") { type = NavType.StringType }) { e ->
                    FoodDetailScreen(nav, foodId = e.str("foodId")!!, entryId = null, date = e.date(), meal = e.meal(), initialGrams = e.str("grams")?.toDoubleOrNull())
                }
                composable(Routes.ENTRY, arguments = listOf(navArgument("entryId") { type = NavType.StringType })) { e ->
                    FoodDetailScreen(nav, foodId = null, entryId = e.str("entryId"), date = LocalDate.now(), meal = null, initialGrams = null)
                }
                composable(Routes.MANUAL, arguments = optional) { e -> ManualFoodScreen(nav, e.date(), e.meal(), e.str("barcode"), e.str("foodId")) }
                composable(Routes.REVIEW, arguments = optional) { e -> ScanReviewScreen(nav, e.str("uri")!!, e.date(), e.meal()) }
                composable(Routes.WEIGHT) { WeightScreen(nav) }
                composable(Routes.BODY) { BodyScreen(nav) }
                composable(Routes.TARGETS) { TargetsScreen(nav) }
                composable(Routes.REMINDERS) { RemindersScreen(nav) }
                composable(Routes.PREMIUM) { PremiumScreen(nav) }
                composable(Routes.RECIPES) { RecipesScreen(nav) }
                composable(Routes.MODERATION) { com.calora.app.ui.profile.ModerationScreen(nav) }
                composable(Routes.RECIPE, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    RecipeEditorScreen(nav, e.str("id")?.takeIf { it != "new" })
                }
                composable(Routes.MY_FOODS) { MyFoodsScreen(nav) }
                composable(Routes.AI_KEY) { AiKeyScreen(nav) }
                composable(Routes.HEALTH) { com.calora.app.ui.profile.HealthScreen(nav) }
            }
        }
        if (showBar) CaloraBottomBar(tab) { nav.switchTab(it) }
    }
}
