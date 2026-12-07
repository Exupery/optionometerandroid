package com.optionometer.android.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.optionometer.android.AppContainer
import com.optionometer.android.ui.chart.PlChartScreen
import com.optionometer.android.ui.home.HomeScreen
import com.optionometer.android.ui.probability.ProbabilityChartScreen
import com.optionometer.android.ui.probability.ProbabilityInputScreen
import com.optionometer.android.ui.probability.ProbabilityViewModel
import com.optionometer.android.ui.screener.ScreenerInputScreen
import com.optionometer.android.ui.screener.ScreenerResultsScreen
import com.optionometer.android.ui.screener.ScreenerViewModel
import com.optionometer.android.ui.settings.SettingsScreen
import com.optionometer.android.ui.settings.SettingsViewModel
import com.optionometer.core.strategy.Strategies

private object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val SCREENER = "screener/{strategyId}"
    const val SCREENER_RESULTS = "screener/{strategyId}/results"
    const val SCREENER_CHART = "screener/{strategyId}/chart/{index}"
    const val PROBABILITY = "probability"
    const val PROBABILITY_CHART = "probability/chart"

    fun screener(id: String) = "screener/$id"
    fun screenerResults(id: String) = "screener/$id/results"
    fun screenerChart(id: String, index: Int) = "screener/$id/chart/$index"
}

@Composable
fun OptionometerNavHost(container: AppContainer) {
    val navController = rememberNavController()
    // Screener and calculator view models are scoped to the activity so the
    // input, results and chart screens of a mode share one instance.
    val activityOwner = checkNotNull(LocalViewModelStoreOwner.current)

    NavHost(navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onStrategy = { navController.navigate(Routes.screener(it.id)) },
                onProbabilityCalculator = { navController.navigate(Routes.PROBABILITY) },
                onSettings = { navController.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.SETTINGS) {
            val vm: SettingsViewModel = viewModel(factory = viewModelFactory {
                initializer { SettingsViewModel(container.settingsRepository) }
            })
            SettingsScreen(vm, onBack = { navController.popBackStack() })
        }
        composable(Routes.SCREENER) { entry ->
            val id = entry.arguments?.getString("strategyId") ?: return@composable
            ScreenerInputScreen(
                viewModel = screenerViewModel(activityOwner, container, id),
                onBack = { navController.popBackStack() },
                onShowResults = { navController.navigate(Routes.screenerResults(id)) { launchSingleTop = true } },
            )
        }
        composable(Routes.SCREENER_RESULTS) { entry ->
            val id = entry.arguments?.getString("strategyId") ?: return@composable
            ScreenerResultsScreen(
                viewModel = screenerViewModel(activityOwner, container, id),
                onBack = { navController.popBackStack() },
                onOpenChart = { index -> navController.navigate(Routes.screenerChart(id, index)) { launchSingleTop = true } },
            )
        }
        composable(
            Routes.SCREENER_CHART,
            arguments = listOf(navArgument("index") { type = NavType.IntType }),
        ) { entry ->
            val id = entry.arguments?.getString("strategyId") ?: return@composable
            val index = entry.arguments?.getInt("index") ?: return@composable
            PlChartScreen(
                viewModel = screenerViewModel(activityOwner, container, id),
                index = index,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.PROBABILITY) {
            ProbabilityInputScreen(
                viewModel = probabilityViewModel(activityOwner, container),
                onBack = { navController.popBackStack() },
                onShowChart = { navController.navigate(Routes.PROBABILITY_CHART) { launchSingleTop = true } },
            )
        }
        composable(Routes.PROBABILITY_CHART) {
            ProbabilityChartScreen(
                viewModel = probabilityViewModel(activityOwner, container),
                onBack = { navController.popBackStack() },
            )
        }
    }
}

@Composable
private fun screenerViewModel(owner: ViewModelStoreOwner, container: AppContainer, strategyId: String): ScreenerViewModel =
    viewModel(
        viewModelStoreOwner = owner,
        key = "screener-$strategyId",
        factory = viewModelFactory { initializer { ScreenerViewModel(Strategies.byId(strategyId), container) } },
    )

@Composable
private fun probabilityViewModel(owner: ViewModelStoreOwner, container: AppContainer): ProbabilityViewModel =
    viewModel(
        viewModelStoreOwner = owner,
        key = "probability",
        factory = viewModelFactory { initializer { ProbabilityViewModel(container) } },
    )
