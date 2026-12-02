package com.discounthunter.android.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WishlistDao {
  @Query("SELECT * FROM wishlist_games ORDER BY addedAtEpochMs DESC")
  fun observeAll(): Flow<List<WishlistEntity>>

  @Query("SELECT * FROM wishlist_games WHERE gameId = :gameId LIMIT 1")
  suspend fun getById(gameId: String): WishlistEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: WishlistEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(entities: List<WishlistEntity>)

  @Query("DELETE FROM wishlist_games WHERE gameId = :gameId")
  suspend fun deleteById(gameId: String)

  @Query("SELECT COUNT(*) FROM wishlist_games")
  suspend fun getCount(): Int

  @Query("DELETE FROM wishlist_games")
  suspend fun deleteAll()
}
