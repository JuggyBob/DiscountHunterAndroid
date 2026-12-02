package com.discounthunter.android.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(tableName = "cached_store_snapshots")
data class CachedStoreSnapshotEntity(
  @PrimaryKey val cacheKey: String,
  val storeId: String,
  val regionCode: String,
  val payloadJson: String,
  val fetchedAtEpochMs: Long,
)

@Dao
interface StoreCacheDao {
  @Query("SELECT * FROM cached_store_snapshots")
  suspend fun getAllSnapshots(): List<CachedStoreSnapshotEntity>

  @Query("SELECT * FROM cached_store_snapshots WHERE cacheKey = :cacheKey LIMIT 1")
  suspend fun getSnapshot(cacheKey: String): CachedStoreSnapshotEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSnapshot(snapshot: CachedStoreSnapshotEntity)

  @Query("DELETE FROM cached_store_snapshots")
  suspend fun clearAll()
}
