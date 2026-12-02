package com.discounthunter.android.domain.logic

import com.discounthunter.android.domain.model.StoreOfferState
import com.discounthunter.android.domain.model.UnifiedGameDeal
import java.text.Normalizer
import kotlin.math.abs

/**
 * Deterministic, wishlist-independent search relevance ranker and noise filter.
 *
 * Normalizes punctuation (e.g. "Steins;Gate" -> "steins gate"), spacing, diacritics,
 * and case so exact or strongly matching titles rank first and noisy unrelated store
 * API matches are excluded.
 */
object SearchRelevanceRanker {

  private val combiningMarksRegex = Regex("""\p{InCombiningDiacriticalMarks}+""")
  private val separatorPunctRegex = Regex("""[:;,\-–—|/\\.\!\?\(\)\[\]{}"“”«»]""")
  private val apostropheRegex = Regex("""['’`´]""")
  private val nonAlphaNumSpaceRegex = Regex("""[^\p{L}\p{N}\s]""")
  private val multiSpaceRegex = Regex("""\s+""")

  data class ScoredDeal(
    val deal: UnifiedGameDeal,
    val tierScore: Int,
    val isNonBaseContent: Boolean,
    val hasExtraEditionMismatch: Boolean,
    val lengthDelta: Int,
    val storeCount: Int,
  )

  fun normalize(raw: String): String {
    val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
    val noAccents = combiningMarksRegex.replace(decomposed, "")
    return noAccents
      .lowercase()
      .replace("™", "")
      .replace("®", "")
      .replace("©", "")
      .replace("&", " and ")
      .replace(apostropheRegex, "")
      .replace(separatorPunctRegex, " ")
      .replace(nonAlphaNumSpaceRegex, " ")
      .replace(multiSpaceRegex, " ")
      .trim()
  }

  fun rankAndFilter(query: String, deals: List<UnifiedGameDeal>): List<UnifiedGameDeal> {
    val normQuery = normalize(query)
    if (normQuery.isEmpty()) return emptyList()
    val queryTokens = normQuery.split(" ").filter { it.isNotEmpty() }
    val collapsedQuery = queryTokens.joinToString("")
    val queryMatchKey = GameMatcher.computeMatchKey(normQuery)

    return deals
      .asSequence()
      .filter { !it.isMysteryUnannounced }
      .mapNotNull { deal ->
        scoreDeal(
          deal = deal,
          normQuery = normQuery,
          queryTokens = queryTokens,
          collapsedQuery = collapsedQuery,
          queryHasEdition = queryMatchKey.editionTag != null,
          queryHasNonBase = queryMatchKey.nonBaseTag != null,
        )
      }
      .sortedWith(
        compareByDescending<ScoredDeal> { it.tierScore }
          .thenBy { it.isNonBaseContent }
          .thenBy { it.hasExtraEditionMismatch }
          .thenBy { it.lengthDelta }
          .thenByDescending { it.storeCount }
          .thenBy { it.deal.canonicalTitle.lowercase() }
          .thenBy { it.deal.id }
      )
      .map { it.deal }
      .toList()
  }

  /**
   * Filters deals already loaded in the Deals feed by title or edition keyword.
   */
  fun matchesInDealsFeed(query: String, deal: UnifiedGameDeal): Boolean {
    val normQuery = normalize(query)
    if (normQuery.isEmpty()) return true
    if (deal.isMysteryUnannounced) return false
    val queryTokens = normQuery.split(" ").filter { it.isNotEmpty() }
    val collapsedQuery = queryTokens.joinToString("")
    val queryMatchKey = GameMatcher.computeMatchKey(normQuery)
    return scoreDeal(
      deal = deal,
      normQuery = normQuery,
      queryTokens = queryTokens,
      collapsedQuery = collapsedQuery,
      queryHasEdition = queryMatchKey.editionTag != null,
      queryHasNonBase = queryMatchKey.nonBaseTag != null,
    ) != null
  }

  private fun scoreDeal(
    deal: UnifiedGameDeal,
    normQuery: String,
    queryTokens: List<String>,
    collapsedQuery: String,
    queryHasEdition: Boolean,
    queryHasNonBase: Boolean,
  ): ScoredDeal? {
    val combinedRawTitle =
      if (!deal.editionNote.isNullOrBlank() &&
        !deal.canonicalTitle.contains(deal.editionNote, ignoreCase = true)
      ) {
        "${deal.canonicalTitle} ${deal.editionNote}"
      } else {
        deal.canonicalTitle
      }

    val normTitle = normalize(deal.canonicalTitle)
    val normFull = normalize(combinedRawTitle)
    val titleKey = GameMatcher.computeMatchKey(deal.canonicalTitle, deal.editionNote)
    val normBase = normalize(titleKey.normalizedBaseTitle)

    val titleTokens = normFull.split(" ").filter { it.isNotEmpty() }
    val collapsedTitle = normalize(deal.canonicalTitle).replace(" ", "")
    val collapsedBase = normBase.replace(" ", "")

    val tierScore =
      when {
        normTitle == normQuery || normBase == normQuery || collapsedTitle == collapsedQuery ||
          collapsedBase == collapsedQuery -> 1000
        normTitle.startsWith("$normQuery ") || normBase.startsWith("$normQuery ") -> 860
        collapsedQuery.length >= 4 &&
          (collapsedTitle.startsWith(collapsedQuery) || collapsedBase.startsWith(collapsedQuery)) -> 800
        " $normFull ".contains(" $normQuery ") -> 720
        allTokensExactMatch(queryTokens, titleTokens) -> 600
        allTokensPrefixMatch(queryTokens, titleTokens) -> 450
        collapsedQuery.length >= 5 &&
          (collapsedTitle.contains(collapsedQuery) || collapsedFullContains(normFull, collapsedQuery)) -> 360
        else -> return null
      }

    val storeCount = deal.storeOffers.values.count { it is StoreOfferState.Available }
    val isNonBase = !queryHasNonBase && titleKey.nonBaseTag != null
    val hasEditionMismatch = !queryHasEdition && titleKey.editionTag != null

    return ScoredDeal(
      deal = deal,
      tierScore = tierScore,
      isNonBaseContent = isNonBase,
      hasExtraEditionMismatch = hasEditionMismatch,
      lengthDelta = abs(normTitle.length - normQuery.length),
      storeCount = storeCount,
    )
  }

  private fun allTokensExactMatch(queryTokens: List<String>, titleTokens: List<String>): Boolean {
    if (queryTokens.isEmpty() || titleTokens.isEmpty()) return false
    return queryTokens.all { qt -> titleTokens.any { tt -> tt == qt } }
  }

  private fun allTokensPrefixMatch(queryTokens: List<String>, titleTokens: List<String>): Boolean {
    if (queryTokens.isEmpty() || titleTokens.isEmpty()) return false
    return queryTokens.all { qt ->
      titleTokens.any { tt ->
        tt == qt ||
          tt.startsWith(qt) ||
          (qt.length >= 4 && tt.contains(qt))
      }
    }
  }

  private fun collapsedFullContains(normFull: String, collapsedQuery: String): Boolean {
    return normFull.replace(" ", "").contains(collapsedQuery)
  }
}
