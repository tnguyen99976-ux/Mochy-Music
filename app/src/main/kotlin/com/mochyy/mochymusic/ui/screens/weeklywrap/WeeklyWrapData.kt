// the numbers behind "Weekly Wrap": the top 10 songs of the last finished week (Monday to Sunday) and how rare each card is, worked out from the play history alone

package com.mochyy.mochymusic.ui.screens.weeklywrap

import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.ui.screens.recap.RecapSong
import com.mochyy.mochymusic.ui.screens.recap.toStoredMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** The 9 rarities, lowest first. [level] is 1 for Common up to 9 for Celestial. */
enum class WeeklyWrapRarity(val level: Int, val label: String) {
    Common(1, "Common"),
    Uncommon(2, "Uncommon"),
    Rare(3, "Rare"),
    SuperRare(4, "Super Rare"),
    Epic(5, "Epic"),
    UltraRare(6, "Ultra Rare"),
    Legendary(7, "Legendary"),
    Mythic(8, "Mythic"),
    Celestial(9, "Celestial");

    companion object {
        fun ofLevel(level: Int): WeeklyWrapRarity = entries[(level - 1).coerceIn(0, entries.size - 1)]
    }
}

/** One card of the pack: [rank] 1 is the most played song of the week. */
@Immutable
data class WeeklyWrapCard(
    val rank: Int,
    val song: RecapSong,
    val plays: Int,
    /** this song's share of every play of the week, in percent (0..100) */
    val sharePercent: Double,
    val rarity: WeeklyWrapRarity,
)

@Immutable
data class WeeklyWrapPack(
    val weekStart: LocalDate,
    /** the Sunday the week ends on */
    val weekEnd: LocalDate,
    val totalPlays: Int,
    /** best song first, at most [WeeklyWrapRules.CardsPerPack] */
    val cards: List<WeeklyWrapCard>,
)

object WeeklyWrapRules {
    const val CardsPerPack = 10

    // the lowest number of plays (and lowest percent of the week) that reaches each rarity, Common first
    private val playsFloor = intArrayOf(1, 3, 5, 8, 12, 17, 23, 31, 46)
    private val shareFloor = doubleArrayOf(0.0, 2.0, 3.5, 5.0, 7.0, 9.0, 12.0, 16.0, 22.0)

    private fun levelFor(floors: IntArray, value: Int): Int = floors.indexOfLast { value >= it }.coerceAtLeast(0)

    private fun levelFor(floors: DoubleArray, value: Double): Int = floors.indexOfLast { value >= it }.coerceAtLeast(0)

    /**
     * The rarity comes from two ratings, one by the number of plays and one by the share of the whole week.
     * Their average is rounded down, and the number 1 song of the week goes up one more step (never past Celestial).
     */
    fun rarityOf(plays: Int, totalPlays: Int, rank: Int): WeeklyWrapRarity {
        val share = if (totalPlays > 0) plays * 100.0 / totalPlays else 0.0
        val byPlays = levelFor(playsFloor, plays)
        val byShare = levelFor(shareFloor, share)
        val bonus = if (rank == 1) 1 else 0
        val index = ((byPlays + byShare) / 2 + bonus).coerceAtMost(WeeklyWrapRarity.entries.size - 1)
        return WeeklyWrapRarity.entries[index]
    }

    /** The Monday of the last week that is already over, so a pack never changes while the person is still listening. */
    fun lastFinishedWeekStart(today: LocalDate): LocalDate =
        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1)

    /** On a Sunday the week ends today, so the wrap is that very week; on any other day it is the last week that is over. */
    fun defaultWeekStart(today: LocalDate): LocalDate =
        if (today.dayOfWeek == DayOfWeek.SUNDAY) {
            today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        } else {
            lastFinishedWeekStart(today)
        }
}

object WeeklyWrapRepository {

    /** The pack for the week starting on [weekStart] (a Monday): this week on a Sunday, otherwise the last finished week. */
    suspend fun load(
        db: MusicDatabase,
        weekStart: LocalDate = WeeklyWrapRules.defaultWeekStart(LocalDate.now()),
    ): WeeklyWrapPack = withContext(Dispatchers.IO) {
        val nextWeek = weekStart.plusWeeks(1)
        val events = db.recapEvents(weekStart.toStoredMillis(), nextWeek.toStoredMillis())
        val total = events.size

        // one row per play, so the plays of a song are just its rows; listening time only breaks ties
        val playsById = HashMap<String, Int>()
        val msById = HashMap<String, Long>()
        for (e in events) {
            playsById[e.songId] = (playsById[e.songId] ?: 0) + 1
            msById[e.songId] = (msById[e.songId] ?: 0L) + e.playTime.coerceAtLeast(0L)
        }

        val songs = playsById.keys.toList().chunked(500).flatMap { db.getSongsByIds(it) }.associateBy { it.id }

        val ranked = playsById.mapNotNull { (id, plays) ->
            val song = songs[id] ?: return@mapNotNull null
            RecapSong(
                id = id,
                title = song.song.title,
                artistName = song.artists.joinToString(", ") { it.name }.ifBlank { song.song.albumName ?: "Unknown artist" },
                artistThumbnailUrl = song.artists.firstNotNullOfOrNull { it.thumbnailUrl },
                thumbnailUrl = song.song.thumbnailUrl,
                playTimeMs = msById[id] ?: 0L,
                plays = plays,
            )
        }.sortedWith(compareByDescending<RecapSong> { it.plays }.thenByDescending { it.playTimeMs })
            .take(WeeklyWrapRules.CardsPerPack)

        val cards = ranked.mapIndexed { index, song ->
            val rank = index + 1
            WeeklyWrapCard(
                rank = rank,
                song = song,
                plays = song.plays,
                sharePercent = if (total > 0) song.plays * 100.0 / total else 0.0,
                rarity = WeeklyWrapRules.rarityOf(song.plays, total, rank),
            )
        }
        WeeklyWrapPack(weekStart = weekStart, weekEnd = weekStart.plusDays(6), totalPlays = total, cards = cards)
    }
}
