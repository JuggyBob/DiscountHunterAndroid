package com.discounthunter.android.domain.logic

sealed interface DescriptionBlock {
  data class Heading(val text: String) : DescriptionBlock

  data class Paragraph(val text: String) : DescriptionBlock

  data class BulletList(val items: List<String>) : DescriptionBlock
}

data class FormattedDescription(
  val blocks: List<DescriptionBlock>,
  val highlights: List<String>,
  val isLong: Boolean,
)

/**
 * Organizes cleaned store description text into readable sections, paragraphs, bullets,
 * and source-derived highlights without inventing facts or exposing raw markup.
 */
object DescriptionFormatter {

  fun format(cleanedText: String): FormattedDescription {
    val rawParagraphs =
      cleanedText
        .replace("\r\n", "\n")
        .split(Regex("""\n{2,}"""))
        .map { it.trim() }
        .filter { it.isNotBlank() }

    val blocks = mutableListOf<DescriptionBlock>()
    val bulletHighlights = mutableListOf<String>()
    val seenParagraphs = mutableSetOf<String>()

    for (chunk in rawParagraphs) {
      val lines = chunk.lines().map { it.trim() }.filter { it.isNotBlank() }
      if (lines.isEmpty()) continue

      val bulletLines = lines.filter { it.startsWith("• ") || it.startsWith("- ") }
      if (bulletLines.size == lines.size) {
        val items =
          bulletLines.map { it.removePrefix("•").removePrefix("-").trim() }.filter { it.isNotBlank() }
        if (items.isNotEmpty()) {
          blocks += DescriptionBlock.BulletList(items)
          if (bulletHighlights.size < 4) {
            items.forEach { item ->
              if (bulletHighlights.size < 4 && item.length in 10..95 && item !in bulletHighlights) {
                bulletHighlights += item
              }
            }
          }
        }
        continue
      }

      if (lines.size == 1 && isLikelySectionHeading(lines.first())) {
        val headingText = lines.first().removeSuffix(":")
        blocks += DescriptionBlock.Heading(headingText)
        continue
      }

      // Mixed heading + bullet list or heading + paragraph inside one chunk
      val firstLine = lines.first()
      if (lines.size > 1 && isLikelySectionHeading(firstLine)) {
        blocks += DescriptionBlock.Heading(firstLine.removeSuffix(":"))
        val rest = lines.drop(1)
        val restBullets = rest.filter { it.startsWith("• ") || it.startsWith("- ") }
        if (restBullets.size == rest.size) {
          val items =
            restBullets.map { it.removePrefix("•").removePrefix("-").trim() }.filter { it.isNotBlank() }
          if (items.isNotEmpty()) {
            blocks += DescriptionBlock.BulletList(items)
            items.forEach { item ->
              if (bulletHighlights.size < 4 && item.length in 10..95 && item !in bulletHighlights) {
                bulletHighlights += item
              }
            }
          }
        } else {
          val joined = rest.joinToString(" ")
          if (seenParagraphs.add(joined.lowercase())) {
            blocks += DescriptionBlock.Paragraph(joined)
          }
        }
        continue
      }

      // Split mixed lines into paragraph + bullets cleanly
      val currentPara = mutableListOf<String>()
      val currentBullets = mutableListOf<String>()

      fun flushPara() {
        if (currentPara.isNotEmpty()) {
          val p = currentPara.joinToString(" ")
          if (seenParagraphs.add(p.lowercase())) {
            blocks += DescriptionBlock.Paragraph(p)
          }
          currentPara.clear()
        }
      }

      fun flushBullets() {
        if (currentBullets.isNotEmpty()) {
          blocks += DescriptionBlock.BulletList(currentBullets.toList())
          if (bulletHighlights.size < 4) {
            currentBullets.forEach { b ->
              if (bulletHighlights.size < 4 && b.length in 10..95 && b !in bulletHighlights) {
                bulletHighlights += b
              }
            }
          }
          currentBullets.clear()
        }
      }

      for (line in lines) {
        if (line.startsWith("• ") || line.startsWith("- ")) {
          flushPara()
          val b = line.removePrefix("•").removePrefix("-").trim()
          if (b.isNotBlank()) currentBullets += b
        } else {
          flushBullets()
          currentPara += line
        }
      }
      flushPara()
      flushBullets()
    }

    val totalChars = cleanedText.length
    val isLong = totalChars > 340 || blocks.size > 3

    return FormattedDescription(
      blocks = blocks,
      highlights = bulletHighlights,
      isLong = isLong,
    )
  }

  private fun isLikelySectionHeading(line: String): Boolean {
    if (line.length > 52) return false
    if (line.endsWith(".") || line.endsWith("!") || line.endsWith("?")) return false
    val words = line.split(Regex("""\s+""")).filter { it.isNotBlank() }
    if (words.isEmpty() || words.size > 7) return false
    if (line.endsWith(":")) return true
    val uppercaseLetters = line.count { it.isUpperCase() }
    val allLetters = line.count { it.isLetter() }
    return allLetters in 4..45 && (uppercaseLetters == allLetters || words.size <= 4)
  }
}
