package by.rowing.sanbaiteam

import android.app.Application
import by.rowing.sanbaiteam.athlete.di.athleteModule
import by.rowing.sanbaiteam.backup.di.backupModule
import by.rowing.sanbaiteam.calculator.di.calculatorModule
import by.rowing.sanbaiteam.core.settings.di.coreSettingsModule
import by.rowing.sanbaiteam.data.di.databaseModule
import by.rowing.sanbaiteam.data.sync.syncDataModule
import by.rowing.sanbaiteam.settings.di.settingsModule
import by.rowing.sanbaiteam.shared.di.sharedAppModule
import by.rowing.sanbaiteam.syncfeature.di.syncFeatureModule
import by.rowing.sanbaiteam.training.di.trainingModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

internal class RowingApp : Application() {
    override fun onCreate() {
        super.onCreate()

        startKoin {
            androidContext(this@RowingApp)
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
    }
}