package by.rowing.sanbaiteam.core.util

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import java.util.UUID

@AllowDetektPublic
actual fun nowInMillis(): Long = System.currentTimeMillis()

@AllowDetektPublic
actual fun newUuid(): String = UUID.randomUUID().toString()