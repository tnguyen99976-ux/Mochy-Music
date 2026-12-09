// WeeklyWrapCollection.kt
// Fork feature: the Weekly Wrap collection. Every month is one set made of its Sundays' packs (4, sometimes 5),
// and the sets stand on a shelf. A pack is "collected" once it was torn open. Nothing is stored but those dates,
// because the cards of any past week can be worked out again from the play history.

package com.mochyy.mochymusic.ui.screens.weeklywrap

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.WeeklyWrapOpenedKey
import com.mochyy.mochymusic.ui.screens.recap.RecapRepository
import com.mochyy.mochymusic.utils.rememberPreference
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

object WeeklyWrapCollection {

    /** the weeks (as their Monday) whose pack was torn open, kept as plain dates in one preference */
    fun parse(raw: String): Set<LocalDate> =
        raw.split(',').mapNotNull { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }.toSet()

    fun withOpened(raw: String, weekStart: LocalDate): String =
        (parse(raw) + weekStart).sorted().joinToString(",")

    /** the Sundays of a month, each one the end of a week and so one pack of that month's set */
    fun sundaysOf(month: YearMonth): List<LocalDate> {
        val first = month.atDay(1).with(TemporalAdjusters.firstInMonth(DayOfWeek.SUNDAY))
        return generateSequence(first) { it.plusWeeks(1) }.takeWhile { YearMonth.from(it) == month }.toList()
    }

    fun weekStartOf(sunday: LocalDate): LocalDate = sunday.minusDays(6)
}

private sealed interface SlotState {
    data object Loading : SlotState
    data object Future : SlotState
    data object Empty : SlotState
    data class Ready(val pack: WeeklyWrapPack) : SlotState
}

private val ShelfInk = Color(0xFFB8B4D0)

/** The shelf: every month since the first song was played, newest on top. */
@Composable
fun WeeklyWrapShelfDialog(onDismiss: () -> Unit) {
    val database = LocalDatabase.current
    val today = remember { LocalDate.now() }
    var firstDay by remember { mutableStateOf<LocalDate?>(null) }
    var openWeek by remember { mutableStateOf<LocalDate?>(null) }
    val openedRaw by rememberPreference(WeeklyWrapOpenedKey, "")
    val opened = remember(openedRaw) { WeeklyWrapCollection.parse(openedRaw) }

    LaunchedEffect(Unit) { firstDay = RecapRepository.firstPlayDate(database) ?: today }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF07060F)) {
            val start = firstDay
            if (start != null) {
                val months = remember(start) {
                    generateSequence(YearMonth.from(today)) { it.minusMonths(1) }
                        .takeWhile { !it.isBefore(YearMonth.from(start)) }
                        .toList()
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    item(key = "title") {
                        Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                            Text(
                                stringResource(R.string.weekly_wrap_shelf_title),
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    items(months, key = { it.toString() }) { month ->
                        MonthShelf(
                            month = month,
                            today = today,
                            opened = opened,
                            onOpenWeek = { openWeek = it },
                        )
                    }
                    item(key = "close") {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Button(onClick = onDismiss) { Text(stringResource(R.string.weekly_wrap_close)) }
                        }
                    }
                }
            }
        }
    }

    openWeek?.let { week ->
        WeeklyWrapDialog(onDismiss = { openWeek = null }, weekStart = week)
    }
}

@Composable
private fun MonthShelf(
    month: YearMonth,
    today: LocalDate,
    opened: Set<LocalDate>,
    onOpenWeek: (LocalDate) -> Unit,
) {
    val sundays = remember(month) { WeeklyWrapCollection.sundaysOf(month) }
    val have = sundays.count { WeeklyWrapCollection.weekStartOf(it) in opened }
    val complete = have == sundays.size
    val monthName = month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.weekly_wrap_month_title, monthName, month.year),
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (complete) {
                    stringResource(R.string.weekly_wrap_set_complete)
                } else {
                    stringResource(R.string.weekly_wrap_set_progress, have, sundays.size)
                },
                color = if (complete) Color(0xFFFFC21A) else ShelfInk,
                fontSize = 13.sp,
                fontWeight = if (complete) FontWeight.Bold else FontWeight.Normal,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            sundays.forEach { sunday ->
                Box(modifier = Modifier.weight(1f)) {
                    ShelfSlot(
                        sunday = sunday,
                        today = today,
                        isOpened = WeeklyWrapCollection.weekStartOf(sunday) in opened,
                        onOpenWeek = onOpenWeek,
                    )
                }
            }
        }
        // the plank the set stands on
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF6A4BC0), Color(0xFF2A1B5E)))),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(
                        if (complete) Color(0xFFFFC21A) else Color(0x66B8A6FF),
                    ),
            )
        }
    }
}

@Composable
private fun ShelfSlot(
    sunday: LocalDate,
    today: LocalDate,
    isOpened: Boolean,
    onOpenWeek: (LocalDate) -> Unit,
) {
    val database = LocalDatabase.current
    val weekStart = WeeklyWrapCollection.weekStartOf(sunday)
    val state by produceState<SlotState>(SlotState.Loading, sunday) {
        value = if (sunday.isAfter(today)) {
            SlotState.Future
        } else {
            val pack = runCatching { WeeklyWrapRepository.load(database, weekStart) }.getOrNull()
            if (pack == null || pack.cards.isEmpty()) SlotState.Empty else SlotState.Ready(pack)
        }
    }
    val dateText = sunday.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
            contentAlignment = Alignment.Center,
        ) {
            when (val current = state) {
                SlotState.Loading -> Unit
                SlotState.Future, SlotState.Empty -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF100F1C))
                            .border(BorderStroke(1.dp, Color(0xFF2A2840)), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (current == SlotState.Future) "?" else "–", color = Color(0xFF4A4766), fontSize = 22.sp)
                    }
                }
                is SlotState.Ready -> {
                    Box(modifier = Modifier.fillMaxSize().clickable { onOpenWeek(weekStart) }) {
                        if (isOpened) {
                            // the best card of that week stands for the pack
                            val best = current.pack.cards.first()
                            CardFront(best, rarityColor(best.rarity))
                        } else {
                            Image(
                                painter = painterResource(R.drawable.weekly_wrap_pack),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.weekly_wrap_slot_sunday, dateText),
            color = ShelfInk,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
