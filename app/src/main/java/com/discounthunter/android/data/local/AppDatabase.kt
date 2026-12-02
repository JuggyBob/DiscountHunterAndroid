package com.discounthunter.android.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [WishlistEntity::class, CachedStoreSnapshotEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun wishlistDao(): WishlistDao

  abstract fun storeCacheDao(): StoreCacheDao

  companion object {
    @Volatile private var instance: AppDatabase? = null

    fun getInstance(context: Context): AppDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "discount_hunter_local.db",
              )
              .build()
              .also { instance = it }
        }
    }
  }
}
