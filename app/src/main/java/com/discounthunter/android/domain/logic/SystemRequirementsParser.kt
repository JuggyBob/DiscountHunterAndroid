package com.discounthunter.android.domain.logic

import com.discounthunter.android.data.remote.HtmlCleaner
import com.discounthunter.android.domain.model.RequirementEntry
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.SystemRequirements

/**
 * Parses and normalizes PC system requirements from store HTML or text fields.
 * - Strips redundant "Minimum:" / "Recommended:" headings already rendered by UI sections
 * - Extracts structured "Label: Value" rows (OS, Processor, Memory, Graphics, Storage, etc.)
 * - Deduplicates identical or repeated entries cleanly
 */
object SystemRequirementsParser {

  private val sectionPrefixRegex =
    Regex(
      """^(?:minimum|recommended)(?:\s+system)?(?:\s+requirements?)?\s*:?\s*$""",
      RegexOption.IGNORE_CASE,
    )

  private val leadingSectionInlineRegex =
    Regex(
      """^(?:minimum|recommended)(?:\s+system)?(?:\s+requirements?)?\s*:\s*""",
      RegexOption.IGNORE_CASE,
    )

  private val knownLabelAliases =
    mapOf(
      "os" to "OS",
      "operating system" to "OS",
      "processor" to "Processor",
      "cpu" to "Processor",
      "memory" to "Memory",
      "ram" to "Memory",
      "graphics" to "Graphics",
      "gpu" to "Graphics",
      "video card" to "Graphics",
      "directx" to "DirectX",
      "network" to "Network",
      "storage" to "Storage",
      "hard drive" to "Storage",
      "hard disk space" to "Storage",
      "sound card" to "Sound Card",
      "vr support" to "VR Support",
      "additional notes" to "Notes",
      "notes" to "Notes",
    )

  fun parse(
    minimumRaw: String?,
    recommendedRaw: String?,
    source: StoreId,
  ): SystemRequirements? {
    val minEntries = parseSingleGroup(minimumRaw)
    val recEntries = parseSingleGroup(recommendedRaw)

    if (minEntries.isEmpty() && recEntries.isEmpty()) return null

    val minText =
      minEntries.takeIf { it.isNotEmpty() }?.joinToString("\n") { entry ->
        if (entry.label != null) "${entry.label}: ${entry.value}" else entry.value
      }
    val recText =
      recEntries.takeIf { it.isNotEmpty() }?.joinToString("\n") { entry ->
        if (entry.label != null) "${entry.label}: ${entry.value}" else entry.value
      }

    return SystemRequirements(
      minimum = minText,
      recommended = recText,
      source = source,
      minimumEntries = minEntries,
      recommendedEntries = recEntries,
    )
  }

  fun parseSingleGroup(raw: String?): List<RequirementEntry> {
    val cleaned = HtmlCleaner.cleanHtmlToPlainText(raw) ?: return emptyList()
    val result = mutableListOf<RequirementEntry>()
    val seenKeys = mutableSetOf<String>()

    for (rawLine in cleaned.lines()) {
      var line = rawLine.trim().removePrefix("•").trim()
      if (line.isBlank()) continue
      if (sectionPrefixRegex.matches(line)) continue
      line = line.replace(leadingSectionInlineRegex, "").trim()
      if (line.isBlank()) continue

      val colonIdx = line.indexOf(':')
      val entry =
        if (colonIdx in 1..28) {
          val rawLabel = line.substring(0, colonIdx).trim()
          val rawValue = line.substring(colonIdx + 1).trim()
          val lowerLabel = rawLabel.lowercase()
          if (lowerLabel == "minimum" || lowerLabel == "recommended") {
            if (rawValue.isBlank()) continue
            RequirementEntry(label = null, value = rawValue)
          } else {
            val normalizedLabel = knownLabelAliases[lowerLabel] ?: rawLabel
            if (rawValue.isBlank()) continue
            RequirementEntry(label = normalizedLabel, value = rawValue)
          }
        } else {
          RequirementEntry(label = null, value = line)
        }

      val dedupeKey =
        "${entry.label?.lowercase().orEmpty()}::${entry.value.lowercase().replace(Regex("""\s+"""), " ")}"
      if (seenKeys.add(dedupeKey)) {
        result += entry
      }
    }
    return result
  }
}
