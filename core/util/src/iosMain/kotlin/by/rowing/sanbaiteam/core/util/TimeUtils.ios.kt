package by.rowing.sanbaiteam.core.util

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import platform.Foundation.NSUUID
import kotlin.time.Clock

@AllowDetektPublic
actual fun nowInMillis(): Long = Clock.System.now().toEpochMilliseconds()

@AllowDetektPublic
actual fun newUuid(): String = NSUUID().UUIDString().lowercase()
