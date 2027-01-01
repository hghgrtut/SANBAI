package by.rowing.sanbaiteam.data.sync

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.core.data.local.sync.CurrentAccountProvider
import by.rowing.sanbaiteam.core.data.local.sync.SyncChangeNotifier
import by.rowing.sanbaiteam.core.data.local.sync.SyncLocalChanges
import by.rowing.sanbaiteam.training.data.trainingimport.TrainingImportStorage
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import org.koin.dsl.bind
import org.koin.dsl.module

internal class SyncSignalBus : SyncChangeNotifier {

    val signals = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    override fun onLocalDataChanged() {
        signals.tryEmit(Unit)
    }
}

@AllowDetektPublic
val syncDataModule = module {
    single { SyncSignalBus() } bind SyncChangeNotifier::class
    single { SecureCrypto() }
    single { SessionStore(
        settings = get(),
        secureCrypto = get(),
    ) }
    single<CurrentAccountProvider> { get<SessionStore>() }
    single<SyncLocalChanges> {
        SyncLocalChanges(
            syncDao = get(),
            notifier = get<SyncChangeNotifier>(),
            currentAccount = get<CurrentAccountProvider>(),
        )
    }
    single<SyncGateway> {
        KtorSyncGateway(
            serverUrlProvider = { get<SessionStore>().serverUrl },
        )
    }
    single {
        SyncEngine(
            gateway = get(),
            sessionStore = get(),
            syncDao = get(),
            importStorage = get(),
        )
    }
    single {
        SyncRepository(
            gateway = get(),
            sessionStore = get(),
            syncDao = get(),
            importStorage = get<TrainingImportStorage>(),
            engine = get(),
            signalBus = get(),
        )
    }
}