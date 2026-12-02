package com.discounthunter.android.config

/**
 * Centralized configuration for external Support and creator profile links.
 *
 * Verification status (checked via web search):
 * - Main YouTube channel (JuggyBob): https://www.youtube.com/@juggybob (verified rhythm/gaming channel by Ivan)
 * - Coding YouTube channel (JuggyCode): https://www.youtube.com/@JuggyCode (verified coding channel)
 * - GitHub profile (JuggyBob): https://github.com/JuggyBob (verified open-source developer profile)
 *
 * Developers can update or override any URL here if a handle changes.
 */
object SupportLinksConfig {
  data class SupportProfile(
    val id: String,
    val label: String,
    val displayName: String,
    val url: String,
    val description: String,
    val isVerified: Boolean,
  )

  val profiles: List<SupportProfile> =
    listOf(
      SupportProfile(
        id = "youtube_main",
        label = "Main YouTube channel",
        displayName = "JuggyBob",
        url = "https://www.youtube.com/@juggybob",
        description = "Gaming videos, playthroughs, and rhythm gaming content",
        isVerified = true,
      ),
      SupportProfile(
        id = "youtube_coding",
        label = "Coding YouTube channel",
        displayName = "JuggyCode",
        url = "https://www.youtube.com/@JuggyCode",
        description = "Software engineering showcases and developer tutorials",
        isVerified = true,
      ),
      SupportProfile(
        id = "github",
        label = "GitHub profile",
        displayName = "JuggyBob",
        url = "https://github.com/JuggyBob",
        description = "Open-source Android, desktop, and tooling projects",
        isVerified = true,
      ),
    )
}
