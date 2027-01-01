package by.rowing.sanbaiteam.syncfeature.presentation.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.core.presentation.compose.ComposeNavigator
import by.rowing.sanbaiteam.core.presentation.compose.composable
import by.rowing.sanbaiteam.syncfeature.presentation.SyncViewModel
import by.rowing.sanbaiteam.syncfeature.presentation.compose.SyncScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@AllowDetektPublic
object SyncNavGraphProvider {

    fun syncNavGraph(
        builder: NavGraphBuilder,
        navigator: ComposeNavigator,
    ) {
        builder.composable<SyncNavigation.Sync, SyncViewModel>(
            viewModelFactory = {
                koinViewModel<SyncViewModel> { parametersOf(navigator) }
            }
        ) { viewModel -> SyncScreen(viewModel = viewModel) }
    }

    fun navigateToSync(
        composeNavigator: ComposeNavigator,
        navOptions: NavOptions,
    ) {
        SyncNavigation.Sync.navigateTo(
            composeNavigator = composeNavigator,
            navOptions = navOptions,
        )
    }
}