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

    companion object {

        const val DATABASE_VERSION = 8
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

        val MIGRATIONS = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
        )
    }
}

private const val TABLE_TRAINING_ATHLETE_PIECE = TrainingDao.TABLE_TRAINING_ATHLETE_PIECE
private const val OLD_AVERAGE_HEART_RATE_COLUMN = "avgHeartRate"
private const val AVERAGE_HEART_RATE_COLUMN = "averageHeartRate"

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