package by.rowing.sanbaiteam.core.data.local

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import by.rowing.sanbaiteam.athlete.data.entity.AthleteEntity
import by.rowing.sanbaiteam.athlete.data.entity.AthletePersonalBestEntity
import by.rowing.sanbaiteam.athlete.data.entity.AthleteWeightEntity
import by.rowing.sanbaiteam.athlete.data.local.AthleteDao
import by.rowing.sanbaiteam.athlete.data.local.AthletePersonalBestDao
import by.rowing.sanbaiteam.athlete.data.local.AthleteWeightDao
import by.rowing.sanbaiteam.core.data.local.RowingDatabase.Companion.DATABASE_VERSION
import by.rowing.sanbaiteam.core.data.local.sync.SyncAthleteMetaEntity
import by.rowing.sanbaiteam.core.data.local.sync.SyncDao
import by.rowing.sanbaiteam.core.data.local.sync.SyncOutboxEntity
import by.rowing.sanbaiteam.core.data.local.sync.SyncStateEntity
import by.rowing.sanbaiteam.core.data.local.sync.SyncTombstoneEntity
import by.rowing.sanbaiteam.core.data.local.sync.SyncTrainingMetaEntity
import by.rowing.sanbaiteam.training.data.entity.SavedTrainingFilterEntity
import by.rowing.sanbaiteam.training.data.entity.TrainingAthletePieceEntity
import by.rowing.sanbaiteam.training.data.entity.TrainingEntity
import by.rowing.sanbaiteam.training.data.local.SavedTrainingFilterDao
import by.rowing.sanbaiteam.training.data.local.TrainingDao

@Database(
    entities = [
        AthleteEntity::class,
        AthletePersonalBestEntity::class,
        AthleteWeightEntity::class,
        TrainingEntity::class,
        TrainingAthletePieceEntity::class,
        SavedTrainingFilterEntity::class,
        SyncAthleteMetaEntity::class,
        SyncTrainingMetaEntity::class,
        SyncOutboxEntity::class,
        SyncTombstoneEntity::class,
        SyncStateEntity::class,
    ],
    version = DATABASE_VERSION,
    exportSchema = false
)
@ConstructedBy(RowingDatabaseConstructor::class)
internal abstract class RowingDatabase : RoomDatabase() {

    abstract fun athleteDao(): AthleteDao
    abstract fun athletePersonalBestDao(): AthletePersonalBestDao
    abstract fun athleteWeightDao(): AthleteWeightDao
    abstract fun trainingDao(): TrainingDao
    abstract fun savedTrainingFilterDao(): SavedTrainingFilterDao
    abstract fun syncDao(): SyncDao

    companion object {

        const val DATABASE_VERSION = 9
        const val DATABASE_NAME = "rowing_database"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "ALTER TABLE `${TrainingDao.TABLE_TRAINING_ATHLETE_PIECE}` ADD COLUMN `sourceFileIndex` INTEGER"
                )
                connection.execSQL(
                    "ALTER TABLE `${TrainingDao.TABLE_TRAINING_ATHLETE_PIECE}` ADD COLUMN `sourceIntervalIndex` INTEGER"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `${SavedTrainingFilterDao.TABLE_SAVED_TRAINING_FILTER}` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `payload` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `training_work_display_setting` (
                        `pieceType` TEXT NOT NULL,
                        `mode` TEXT NOT NULL,
                        PRIMARY KEY(`pieceType`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `training_detail_hidden_field` (
                        `field` TEXT NOT NULL,
                        PRIMARY KEY(`field`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `${AthleteWeightDao.TABLE_NAME}` (
                        `athleteId` INTEGER NOT NULL,
                        `dateMillis` INTEGER NOT NULL,
                        `weightTenths` INTEGER NOT NULL,
                        PRIMARY KEY(`athleteId`, `dateMillis`),
                        FOREIGN KEY(`athleteId`) REFERENCES `athlete_entity`(`id`)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                connection.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_athlete_weight_athleteId`
                        ON `${AthleteWeightDao.TABLE_NAME}` (`athleteId`)
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("DROP TABLE IF EXISTS `training_detail_hidden_field`")
                connection.execSQL("DROP TABLE IF EXISTS `training_work_display_setting`")
            }
        }

        // В коммите «Ватты» поле avgHeartRate переименовали в averageHeartRate без повышения
        // версии БД, поэтому миграции 5→6 и 6→7 колонку не переименовывают. Условие нужно,
        // потому что у БД, созданных уже после переименования, колонка называется иначе.
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(connection: SQLiteConnection) {
                if (connection.hasColumn(TABLE_TRAINING_ATHLETE_PIECE, OLD_AVERAGE_HEART_RATE_COLUMN)) {
                    connection.execSQL(
                        "ALTER TABLE `$TABLE_TRAINING_ATHLETE_PIECE` " +
                                "RENAME COLUMN `$OLD_AVERAGE_HEART_RATE_COLUMN` TO `$AVERAGE_HEART_RATE_COLUMN`"
                    )
                }
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(connection: SQLiteConnection) {
                listOf(
                    CREATE_TABLE_SYNC_ATHLETE_META,
                    CREATE_TABLE_SYNC_TRAINING_META,
                    CREATE_TABLE_SYNC_OUTBOX,
                    CREATE_TABLE_SYNC_TOMBSTONE,
                    CREATE_TABLE_SYNC_STATE,
                    CREATE_INDEX_SYNC_OUTBOX_ENTITY_TYPE_ENTITY_KEY,
                    CREATE_INDEX_SYNC_ATHLETE_META_LOCAL_ATHLETE_ID,
                    CREATE_INDEX_SYNC_ATHLETE_META_SYNC_ID,
                    CREATE_INDEX_SYNC_TRAINING_META_LOCAL_TRAINING_ID,
                    CREATE_INDEX_SYNC_TRAINING_META_SYNC_ID,
                )
                connection.execSQL(
                    """
                    INSERT INTO `sync_athlete_meta` (`localAthleteId`, `syncId`, `ownerAccountId`)
                    SELECT `id`, $MIGRATION_UUID_EXPRESSION, NULL FROM `athlete_entity`
                    """.trimIndent()
                )
                connection.execSQL(
                    """
                    INSERT INTO `sync_training_meta` (
                        `localTrainingId`,
                        `syncId`,
                        `ownerAccountId`,
                        `sourceFileSha256`,
                        `sourceFileSizeBytes`,
                        `sourceFileExtension`,
                        `sourceFileDirty`
                    )
                    SELECT `id`, $MIGRATION_UUID_EXPRESSION, NULL, NULL, NULL, NULL, 1
                    FROM `table_training`
                    """.trimIndent()
                )
                connection.execSQL(
                    """
                    INSERT INTO `sync_outbox` (`entityType`, `entityKey`, `version`, `updatedAtMillis`)
                    SELECT 'ATHLETE', `syncId`, 1, strftime('%s', 'now') * 1000
                    FROM `sync_athlete_meta`
                    """.trimIndent()
                )
                connection.execSQL(
                    """
                    INSERT INTO `sync_outbox` (`entityType`, `entityKey`, `version`, `updatedAtMillis`)
                    SELECT 'WEIGHT', m.`syncId` || '|' || w.`dateMillis`, 1, strftime('%s', 'now') * 1000
                    FROM `athlete_weight` w
                    INNER JOIN `sync_athlete_meta` m ON w.`athleteId` = m.`localAthleteId`
                    """.trimIndent()
                )
                connection.execSQL(
                    """
                    INSERT INTO `sync_outbox` (`entityType`, `entityKey`, `version`, `updatedAtMillis`)
                    SELECT 'TRAINING', `syncId`, 1, strftime('%s', 'now') * 1000
                    FROM `sync_training_meta`
                    """.trimIndent()
                )
            }
        }

        val MIGRATIONS = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
        )
    }
}

private const val TABLE_TRAINING_ATHLETE_PIECE = TrainingDao.TABLE_TRAINING_ATHLETE_PIECE
private const val OLD_AVERAGE_HEART_RATE_COLUMN = "avgHeartRate"
private const val AVERAGE_HEART_RATE_COLUMN = "averageHeartRate"
private const val MIGRATION_UUID_EXPRESSION =
    "lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-4' || " +
            "substr(hex(randomblob(2)), 2) || '-' || " +
            "substr('89ab', (random() & 3) + 1, 1) || substr(hex(randomblob(2)), 2) || '-' || " +
            "hex(randomblob(6)))"

private val CREATE_TABLE_SYNC_ATHLETE_META = """
    CREATE TABLE IF NOT EXISTS `sync_athlete_meta` (
        `localAthleteId` INTEGER NOT NULL,
        `syncId` TEXT NOT NULL,
        `ownerAccountId` TEXT,
        PRIMARY KEY(`localAthleteId`),
        FOREIGN KEY(`localAthleteId`) REFERENCES `athlete_entity`(`id`)
            ON UPDATE NO ACTION ON DELETE CASCADE
    )
""".trimIndent()
private val CREATE_TABLE_SYNC_TRAINING_META = """
CREATE TABLE IF NOT EXISTS `sync_training_meta` (
    `localTrainingId` INTEGER NOT NULL,
    `syncId` TEXT NOT NULL,
    `ownerAccountId` TEXT,
    `sourceFileSha256` TEXT,
    `sourceFileSizeBytes` INTEGER,
    `sourceFileExtension` TEXT,
    `sourceFileDirty` INTEGER NOT NULL,
    PRIMARY KEY(`localTrainingId`),
    FOREIGN KEY(`localTrainingId`) REFERENCES `table_training`(`id`)
        ON UPDATE NO ACTION ON DELETE CASCADE
)
""".trimIndent()
private val CREATE_TABLE_SYNC_OUTBOX = """
CREATE TABLE IF NOT EXISTS `sync_outbox` (
    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    `entityType` TEXT NOT NULL,
    `entityKey` TEXT NOT NULL,
    `version` INTEGER NOT NULL,
    `updatedAtMillis` INTEGER NOT NULL
)
""".trimIndent()
private val CREATE_TABLE_SYNC_TOMBSTONE = """
CREATE TABLE IF NOT EXISTS `sync_tombstone` (
    `entityType` TEXT NOT NULL,
    `entityKey` TEXT NOT NULL,
    `deletedAtMillis` INTEGER NOT NULL,
    PRIMARY KEY(`entityType`, `entityKey`)
)
""".trimIndent()
private val CREATE_TABLE_SYNC_STATE = """
CREATE TABLE IF NOT EXISTS `sync_state` (
    `key` TEXT NOT NULL,
    `value` TEXT NOT NULL,
    PRIMARY KEY(`key`)
)
""".trimIndent()
private const val CREATE_INDEX_SYNC_ATHLETE_META_LOCAL_ATHLETE_ID =
    "CREATE INDEX IF NOT EXISTS `index_sync_athlete_meta_localAthleteId` ON `sync_athlete_meta` (`localAthleteId`)"
private const val CREATE_INDEX_SYNC_ATHLETE_META_SYNC_ID =
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_sync_athlete_meta_syncId` ON `sync_athlete_meta` (`syncId`)"
private const val CREATE_INDEX_SYNC_TRAINING_META_LOCAL_TRAINING_ID =
    "CREATE INDEX IF NOT EXISTS `index_sync_training_meta_localTrainingId` ON `sync_training_meta` (`localTrainingId`)"
private const val CREATE_INDEX_SYNC_TRAINING_META_SYNC_ID =
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_sync_training_meta_syncId` ON `sync_training_meta` (`syncId`)"
private const val CREATE_INDEX_SYNC_OUTBOX_ENTITY_TYPE_ENTITY_KEY = "CREATE UNIQUE INDEX IF NOT EXISTS " +
        "`index_sync_outbox_entityType_entityKey` ON `sync_outbox` (`entityType`, `entityKey`)"

private fun SQLiteConnection.hasColumn(
    table: String,
    column: String
): Boolean {
    val statement = prepare("PRAGMA table_info(`$table`)")
    return try {
        var found = false
        while (!found && statement.step()) {
            found = statement.getText(index = 1) == column
        }
        found
    } finally {
        statement.close()
    }
}

@Suppress("NO_ACTUAL_FOR_EXPECT")
internal expect object RowingDatabaseConstructor : RoomDatabaseConstructor<RowingDatabase> {
    override fun initialize(): RowingDatabase
}