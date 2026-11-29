package by.rowing.sanbaiteam.core.settings.di

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import com.russhwolf.settings.Settings
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Системное key-value хранилище настроек (SharedPreferences на Android, NSUserDefaults на iOS).
 *
 * Живёт в инфраструктурном модуле, а не в `feature:settings`, чтобы настройки могли
 * использовать и data-, и feature-модули без обратной зависимости от фичи.
 */
@AllowDetektPublic
val coreSettingsModule: Module = module {
    single<Settings> { Settings() }
}
