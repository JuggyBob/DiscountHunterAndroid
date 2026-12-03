package com.discounthunter.android.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "wishlist_games")
data class WishlistEntity(
  @PrimaryKey val gameId: String,
  val title: String,
  val editionNote: String?,
  val coverImageUrl: String?,
  val coverSource: String?,
  val bestStoreId: String?,
  val bestPriceFormatted: String?,
  val bestOriginalFormatted: String?,
  val bestCurrencyCode: String?,
  val bestAmountMinor: Long?,
  val bestDiscountPercent: Int,
  val isConfirmedFree: Boolean,
  val bestStorePageUrl: String?,
  val steamAppId: String?,
  val epicNamespace: String?,
  val epicOfferId: String?,
  val epicSlug: String?,
  val gogProductId: String?,
  val gogSlug: String?,
  val addedAtEpochMs: Long,
  val lastUpdatedEpochMs: Long,
  val isSampleData: Boolean,
)
