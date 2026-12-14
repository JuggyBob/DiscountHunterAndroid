package com.discounthunter.android

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.discounthunter.android.data.local.AppDatabase
import com.discounthunter.android.data.repository.WishlistRepository
import com.discounthunter.android.domain.model.PriceInfo
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreIdentifiers
import com.discounthunter.android.domain.model.StoreOffer
import com.discounthunter.android.domain.model.StoreOfferState
import com.discounthunter.android.domain.model.UnifiedGameDeal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiscountHunterRobolectricTest {

  private lateinit var db: AppDatabase
  private lateinit var wishlistRepo: WishlistRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    wishlistRepo = WishlistRepository(db.wishlistDao())
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `wishlist toggle, removeAll, and undo restore persist reliably in Room`() = runTest {
    val deal =
      UnifiedGameDeal(
        id = "match:hades__std__base",
        canonicalTitle = "Hades",
        coverImageUrl = "https://example.com/hades.jpg",
        coverSource = StoreId.STEAM,
        identifiers = StoreIdentifiers(steamAppId = "1145360"),
        storeOffers =
          mapOf(
            StoreId.STEAM to
              StoreOfferState.Available(
                StoreOffer(
                  store = StoreId.STEAM,
                  storeItemId = "1145360",
                  title = "Hades",
                  price = PriceInfo(999L, 2499L, "USD", "$9.99", "$24.99", 60, false, "US"),
                  storePageUrl = "https://store.steampowered.com/app/1145360/",
                )
              )
          ),
        bestAvailableOffer =
          StoreOffer(
            store = StoreId.STEAM,
            storeItemId = "1145360",
            title = "Hades",
            price = PriceInfo(999L, 2499L, "USD", "$9.99", "$24.99", 60, false, "US"),
            storePageUrl = "https://store.steampowered.com/app/1145360/",
          ),
        isFreeOffer = false,
        lastUpdatedEpochMs = 1000L,
      )

    val added = wishlistRepo.toggleWishlist(deal)
    assertTrue(added)

    val entities = wishlistRepo.wishlistEntitiesFlow.first()
    assertEquals(1, entities.size)
    assertEquals("Hades", entities[0].title)

    val backup = wishlistRepo.removeAllReturningBackup(entities)
    assertTrue(wishlistRepo.wishlistEntitiesFlow.first().isEmpty())

    wishlistRepo.restoreAll(backup)
    val restoredEntities = wishlistRepo.wishlistEntitiesFlow.first()
    assertEquals(1, restoredEntities.size)

    // Mapping cached entity without live network deals must preserve discount badge & original price
    val offlineMapped = wishlistRepo.mapEntitiesToDeals(restoredEntities, emptyMap())
    assertEquals(1, offlineMapped.size)
    val cachedPrice = offlineMapped[0].bestAvailableOffer?.price
    assertTrue(cachedPrice?.isDiscounted == true)
    assertEquals(60, cachedPrice?.discountPercent)
    assertEquals("$24.99", cachedPrice?.formattedOriginal)
  }
}
