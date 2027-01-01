package by.rowing.sanbaiteam.syncfeature.di

import by.rowing.sanbaiteam.syncfeature.presentation.SyncViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val syncFeatureModule = module { viewModelOf(::SyncViewModel) }