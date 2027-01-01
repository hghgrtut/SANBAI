package by.rowing.sanbaiteam.athlete.di

import by.rowing.sanbaiteam.athlete.data.repository.AthletesRepository
import by.rowing.sanbaiteam.athlete.data.repository.AthletesRepositoryImpl
import by.rowing.sanbaiteam.athlete.presentation.add.AddAthleteViewModel
import by.rowing.sanbaiteam.athlete.presentation.chart.AthleteWeightChartViewModel
import by.rowing.sanbaiteam.athlete.presentation.detail.AthleteDetailViewModel
import by.rowing.sanbaiteam.athlete.presentation.list.AthletesViewModel
import by.rowing.sanbaiteam.core.data.local.sync.CurrentAccountProvider
import by.rowing.sanbaiteam.core.data.local.sync.SyncDao
import by.rowing.sanbaiteam.core.data.local.sync.SyncLocalChanges
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val athleteModule = module {
    single<AthletesRepository> {
        AthletesRepositoryImpl(
            dao = get(),
            personalBestDao = get(),
            weightDao = get(),
            syncDao = get<SyncDao>(),
            syncLocalChanges = get<SyncLocalChanges>(),
            currentAccount = get<CurrentAccountProvider>(),
        )
    }

    viewModelOf(::AthletesViewModel)
    viewModelOf(::AddAthleteViewModel)
    viewModelOf(::AthleteDetailViewModel)
    viewModelOf(::AthleteWeightChartViewModel)
}