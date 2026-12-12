package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities =
    [
      InspectionReportEntity::class,
      ObservationEntity::class,
      InspectionImageEntity::class,
      PendingSyncTaskEntity::class,
    ],
  version = 1,
  exportSchema = false,
)
abstract class SnagProDatabase : RoomDatabase() {
  abstract fun inspectionDao(): InspectionDao

  companion object {
    @Volatile private var instance: SnagProDatabase? = null

    fun getInstance(context: Context): SnagProDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                SnagProDatabase::class.java,
                "snagpro_hvac.db",
              )
              .build()
              .also { instance = it }
        }
    }
  }
}
