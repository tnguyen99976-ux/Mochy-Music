// RandomSongGames.kt
// Fork feature: three small games that pick a random song from the library, opened from the music games menu.
// 1) Lucky wheel  2) Mystery box (10 boxes)  3) Card draw

package com.mochyy.mochymusic.ui.screens.library

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.Song
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.random.Random

internal const val GameWheel = 0
internal const val GameBoxes = 1
internal const val GameCards = 2

/** one of the three song-picking games, opened from the music games menu; Back returns to that menu */
@Composable
fun SongGameDialog(
    game: Int,
    songs: List<Song>,
    onPlay: (Song) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by remember { mutableStateOf<Song?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    when (game) {
                        GameWheel -> R.string.game_wheel_name
                        GameBoxes -> R.string.game_box_name
                        else -> R.string.game_cards_name
                    },
                ),
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                when (game) {
                    GameWheel -> LuckyWheel(songs) { picked = it }
                    GameBoxes -> MysteryBoxes(songs) { picked = it }
                    else -> CardDraw(songs) { picked = it }
                }
                picked?.let { song ->
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = song.song.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = song.artists.joinToString(", ") { it.name },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = picked != null, onClick = { picked?.let(onPlay) }) {
                Text(text = stringResource(R.string.random_game_play))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.games_back)) }
        },
    )
}

// ---------------------------------------------------------------- 1) lucky wheel

@Composable
private fun LuckyWheel(songs: List<Song>, onPicked: (Song?) -> Unit) {
    val segments = remember(songs) { songs.shuffled().take(8) }
    val count = segments.size
    val sweep = 360f / count
    val rotation = remember { Animatable(0f) }
    var spinning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val scheme = MaterialTheme.colorScheme
    val palette = listOf(
        scheme.primary to scheme.onPrimary,
        scheme.secondary to scheme.onSecondary,
        scheme.tertiary to scheme.onTertiary,
        scheme.primaryContainer to scheme.onPrimaryContainer,
        scheme.secondaryContainer to scheme.onSecondaryContainer,
        scheme.tertiaryContainer to scheme.onTertiaryContainer,
    )
    val edge = scheme.surface
    val pointer = scheme.error
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true } }

    LaunchedEffect(Unit) { onPicked(null) }

    fun spin() {
        if (spinning) return
        spinning = true
        onPicked(null)
        val winner = Random.nextInt(count)
        // lands somewhere inside the winner's slice, not always on its exact middle
        val offset = (Random.nextFloat() - 0.5f) * sweep * 0.7f
        val wanted = (((-winner * sweep + offset) % 360f) + 360f) % 360f
        val target = ceil(rotation.value / 360f) * 360f + 360f * 4f + wanted
        scope.launch {
            rotation.animateTo(target, tween(durationMillis = 4200, easing = FastOutSlowInEasing))
            spinning = false
            onPicked(segments[winner])
        }
    }

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(260.dp), contentAlignment = Alignment.BottomCenter) {
            Canvas(modifier = Modifier.size(240.dp).graphicsLayer { rotationZ = rotation.value }) {
                val radius = size.minDimension / 2f
                segments.forEachIndexed { i, _ ->
                    val start = i * sweep - 90f - sweep / 2f
                    drawArc(color = palette[i % palette.size].first, startAngle = start, sweepAngle = sweep, useCenter = true)
                    drawArc(color = edge, startAngle = start, sweepAngle = sweep, useCenter = true, style = Stroke(width = 3f))
                }
                paint.textSize = 11.dp.toPx()
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    segments.forEachIndexed { i, song ->
                        val title = song.song.title
                        paint.color = palette[i % palette.size].second.toArgb()
                        native.save()
                        native.rotate(i * sweep, center.x, center.y)
                        native.drawText(if (title.length > 9) title.take(9) + "…" else title, center.x, center.y - radius * 0.62f, paint)
                        native.restore()
                    }
                }
            }
            Canvas(modifier = Modifier.size(24.dp).align(Alignment.TopCenter)) {
                val path = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width / 2f, size.height)
                    close()
                }
                drawPath(path, color = pointer)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(enabled = !spinning, onClick = { spin() }) {
            Text(text = stringResource(R.string.game_spin))
        }
    }
}

// ---------------------------------------------------------------- 2) mystery box

@Composable
private fun MysteryBoxes(songs: List<Song>, onPicked: (Song?) -> Unit) {
    var round by remember { mutableIntStateOf(0) }
    // ten boxes, each hides a different song (repeats only if the library has fewer than ten)
    val prizes = remember(songs, round) {
        val pool = songs.shuffled()
        List(10) { pool[it % pool.size] }
    }
    var chosen by remember(round) { mutableStateOf<Int?>(null) }
    LaunchedEffect(round) { onPicked(null) }

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(if (chosen == null) R.string.game_pick_box else R.string.game_box_opened),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in 0 until 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (col in 0 until 5) {
                        val index = row * 5 + col
                        val shape = RoundedCornerShape(12.dp)
                        val isChosen = chosen == index
                        Surface(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(shape)
                                .clickable(enabled = chosen == null) {
                                    chosen = index
                                    onPicked(prizes[index])
                                },
                            shape = shape,
                            color = when {
                                isChosen -> MaterialTheme.colorScheme.primary
                                chosen != null -> MaterialTheme.colorScheme.surfaceVariant
                                else -> MaterialTheme.colorScheme.secondaryContainer
                            },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = when {
                                        isChosen -> "🎉"
                                        chosen != null -> "🎵"
                                        else -> "🎁"
                                    },
                                    fontSize = 22.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (chosen != null) {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = { round++ }) {
                Text(text = stringResource(R.string.game_reshuffle))
            }
        }
    }
}

// ---------------------------------------------------------------- 3) card draw

private val CardSuits = listOf("♠", "♥", "♦", "♣")
private val CardRed = Color(0xFFD32F2F)
private val CardInk = Color(0xFF222222)

@Composable
private fun CardDraw(songs: List<Song>, onPicked: (Song?) -> Unit) {
    var round by remember { mutableIntStateOf(0) }
    // six cards, each one decides its own random song
    val cards = remember(songs, round) {
        val pool = songs.shuffled()
        List(6) { pool[it % pool.size] }
    }
    val suits = remember(round) { List(6) { CardSuits.random() } }
    val flipped = remember(round) { mutableStateListOf(false, false, false, false, false, false) }
    LaunchedEffect(round) { onPicked(null) }

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = stringResource(R.string.game_pick_card), style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in 0 until 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (col in 0 until 3) {
                        val index = row * 3 + col
                        FlipCard(
                            title = cards[index].song.title,
                            suit = suits[index],
                            flipped = flipped[index],
                            onClick = {
                                flipped[index] = true
                                onPicked(cards[index])
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        if (flipped.any { it }) {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = { round++ }) {
                Text(text = stringResource(R.string.game_reshuffle))
            }
        }
    }
}

@Composable
private fun FlipCard(title: String, suit: String, flipped: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val turn by animateFloatAsState(targetValue = if (flipped) 180f else 0f, animationSpec = tween(450), label = "cardFlip")
    val shape = RoundedCornerShape(10.dp)
    val faceUp = turn > 90f
    Surface(
        modifier = modifier
            .aspectRatio(0.68f)
            .graphicsLayer {
                rotationY = turn
                cameraDistance = 12f * density
            }
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (faceUp) Color.White else MaterialTheme.colorScheme.primary,
    ) {
        if (faceUp) {
            // the card is mirrored once it is past halfway, so its face is turned back
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationY = 180f }
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = suit,
                    fontSize = 26.sp,
                    color = if (suit == "♥" || suit == "♦") CardRed else CardInk,
                )
                Text(
                    text = title,
                    fontSize = 11.sp,
                    color = CardInk,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Box(contentAlignment = Alignment.Center) {
                Text(text = "?", fontSize = 30.sp, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}
