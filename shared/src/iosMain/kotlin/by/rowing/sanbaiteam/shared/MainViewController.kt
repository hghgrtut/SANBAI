package by.rowing.sanbaiteam.shared

import androidx.compose.ui.window.ComposeUIViewController
import by.rowing.sanbaiteam.athlete.di.athleteModule
import by.rowing.sanbaiteam.backup.di.backupModule
import by.rowing.sanbaiteam.calculator.di.calculatorModule
import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.core.settings.di.coreSettingsModule
import by.rowing.sanbaiteam.data.di.databaseModule
import by.rowing.sanbaiteam.data.sync.syncDataModule
import by.rowing.sanbaiteam.settings.di.settingsModule
import by.rowing.sanbaiteam.shared.di.sharedAppModule
import by.rowing.sanbaiteam.syncfeature.di.syncFeatureModule
import by.rowing.sanbaiteam.training.di.trainingModule
import by.rowing.sanbaiteam.uikit.component.IosBackGestureHandler
import org.koin.core.context.startKoin
import platform.UIKit.UIViewController

@AllowDetektPublic
fun mainViewController(): UIViewController {
    startKoin {
        modules(
            sharedAppModule,
            athleteModule,
            calculatorModule,
            coreSettingsModule,
            databaseModule,
            backupModule,
            trainingModule,
            settingsModule,
            syncDataModule,
            syncFeatureModule,
        )
    }
    val controller = ComposeUIViewController { App() }
    IosBackGestureHandler.attachToView(controller.view)
    return controller
}
