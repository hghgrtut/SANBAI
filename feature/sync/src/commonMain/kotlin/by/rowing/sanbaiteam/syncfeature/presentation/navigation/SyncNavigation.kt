package by.rowing.sanbaiteam.syncfeature.presentation.navigation

import by.rowing.sanbaiteam.core.presentation.compose.NavigationDestination
import kotlinx.serialization.Serializable

internal sealed interface SyncNavigation {

    @Serializable
    data object Sync : NavigationDestination<Unit>
}