package by.rowing.sanbaiteam.core.data.local.sync

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Текущий авторизованный аккаунт; `null` — приложение работает локально без аккаунта. */
@AllowDetektPublic
interface CurrentAccountProvider {

    val currentUserId: String?

    val userIdFlow: Flow<String?>

    companion object {

        val None: CurrentAccountProvider = object : CurrentAccountProvider {
            override val currentUserId: String? = null
            override val userIdFlow: Flow<String?> = flowOf(null)
        }
    }
}

/** Сигнал о локальном изменении данных для планировщика фоновой (в пределах приложения) синхронизации. */
@AllowDetektPublic
interface SyncChangeNotifier {

    fun onLocalDataChanged()

    companion object {

        val NoOp: SyncChangeNotifier = object : SyncChangeNotifier {
            override fun onLocalDataChanged() = Unit
        }
    }
}

/** Попытка изменить данные, принадлежащие другому аккаунту (read-only тренер). */
@AllowDetektPublic
class ReadOnlyDataException(message: String = "Data is read-only") : IllegalStateException(message)
