// WeeklyWrapPromo.kt
// Fork feature: on Sunday a sheet slides up over three quarters of the screen and offers the Weekly Wrap pack.
// It shows once per Sunday, only when that week has songs, and can be closed by Not now, a tap outside, a swipe down or Back.

package com.mochyy.mochymusic.ui.screens.weeklywrap

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.WeeklyWrapPromoSeenKey
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Put this once near the top of the app. On a Sunday, when [enabled] and the week has at least one song,
 * it shows the promo sheet one time, and the button opens the Weekly Wrap of that week.
 */
@Composable
fun WeeklyWrapPromoHost(enabled: Boolean) {
    val database = LocalDatabase.current
    val today = remember { LocalDate.now() }
    var seenOn by rememberPreference(WeeklyWrapPromoSeenKey, "")
    var showPromo by remember { mutableStateOf(false) }
    var showWrap by remember { mutableStateOf(false) }

    LaunchedEffect(enabled, seenOn) {
        if (!enabled || today.dayOfWeek != DayOfWeek.SUNDAY || seenOn == today.toString()) return@LaunchedEffect
        delay(1500)
        val pack = runCatching {
            WeeklyWrapRepository.load(database, WeeklyWrapRules.defaultWeekStart(today))
        }.getOrNull()
        if (pack != null && pack.cards.isNotEmpty()) {
            // remembered as soon as it shows, so closing the app doesn't bring it back the same day
            seenOn = today.toString()
            showPromo = true
        }
    }

    if (showPromo) {
        WeeklyWrapPromo(
            onOpen = {
                showPromo = false
                showWrap = true
            },
            onDismiss = { showPromo = false },
        )
    }
    if (showWrap) {
        WeeklyWrapDialog(
            onDismiss = { showWrap = false },
            weekStart = WeeklyWrapRules.defaultWeekStart(today),
        )
    }
}

@Composable
fun WeeklyWrapPromo(onOpen: () -> Unit, onDismiss: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { visible = true }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // the empty top quarter: a tap there closes the sheet
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
            contentAlignment = Alignment.BottomCenter,
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(450)) + fadeIn(tween(450)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.75f)
                        .offset { IntOffset(0, dragY.roundToInt()) }
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(Color(0xFF0B0820))
                        // taps on the sheet itself must not reach the closing box behind it
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                        .draggable(
                            state = rememberDraggableState { delta -> dragY = (dragY + delta).coerceAtLeast(0f) },
                            orientation = Orientation.Vertical,
                            onDragStopped = {
                                if (dragY > 200f) onDismiss() else dragY = 0f
                            },
                        ),
                ) {
                    Image(
                        painter = painterResource(R.drawable.weekly_wrap_promo),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )

                    // the title sits in the calm top part of the picture
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.weekly_wrap_promo_title),
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.weekly_wrap_promo_text),
                            color = Color(0xFFD6D2F0),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                    }

                    // a dark fade under the button so it stays readable on any phone shape
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(220.dp)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC05030F)))),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Button(
                            onClick = onOpen,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(26.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF7B4DFF),
                                contentColor = Color.White,
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.weekly_wrap_promo_open),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = stringResource(R.string.weekly_wrap_promo_later),
                                color = Color(0xFFD6D2F0),
                            )
                        }
                    }
                }
            }
        }
    }
}
