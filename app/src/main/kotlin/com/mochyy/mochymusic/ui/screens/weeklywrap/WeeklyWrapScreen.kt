// WeeklyWrapScreen.kt
// Fork feature: "Weekly Wrap", a card pack with the top 10 songs of the last finished week.
// Tear the pack, then flip the cards one by one from number 10 up to number 1. Pure Compose, no extra library.

package com.mochyy.mochymusic.ui.screens.weeklywrap

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.WeeklyWrapOpenedKey
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.random.Random
import kotlin.math.sin

// every card image is 1024 x 1536 and these are the places inside it, measured on the real pictures
private const val CardW = 1024f
private const val CardH = 1536f
private const val CoverX = 98f
private const val CoverY = 114f
private const val CoverW = 829f
private const val CoverH = 859f
private const val NameX = 175f
private const val NameY = 1000f
private const val NameW = 675f
private const val NameH = 222f
private const val PlateX = 210f
private const val PlateY = 1248f
private const val PlateW = 605f
private const val PlateH = 107f

// the tear line of the pack picture as a part of its height, the picture above it is the cap that comes off
private const val PackTearFraction = 0.061f
private const val PackRatio = 832f / 1448f

private enum class WrapPhase { Pack, Cards, Summary }

/** The whole Weekly Wrap on top of the app. Back or Close leaves it. */
@Composable
fun WeeklyWrapDialog(
    onDismiss: () -> Unit,
    weekStart: LocalDate = WeeklyWrapRules.defaultWeekStart(LocalDate.now()),
) {
    val database = LocalDatabase.current
    var pack by remember { mutableStateOf<WeeklyWrapPack?>(null) }
    LaunchedEffect(weekStart) { pack = WeeklyWrapRepository.load(database, weekStart) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF07060F)) {
            val loaded = pack
            when {
                loaded == null -> Unit
                loaded.cards.isEmpty() -> EmptyWeek(loaded, onDismiss)
                else -> WrapFlow(loaded, onDismiss)
            }
        }
    }
}

@Composable
private fun weekRangeText(pack: WeeklyWrapPack): String {
    val format = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    return stringResource(R.string.weekly_wrap_week_range, pack.weekStart.format(format), pack.weekEnd.format(format))
}

@Composable
private fun EmptyWeek(pack: WeeklyWrapPack, onDismiss: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.weekly_wrap_title), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(weekRangeText(pack), color = Color(0xFFB8B4D0), fontSize = 14.sp)
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.weekly_wrap_empty),
            color = Color.White,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onDismiss) { Text(stringResource(R.string.weekly_wrap_close)) }
    }
}

@Composable
private fun WrapFlow(pack: WeeklyWrapPack, onDismiss: () -> Unit) {
    // opened from the worst card to the best one
    val order = remember(pack) { pack.cards.sortedByDescending { it.rank } }
    var phase by remember { mutableStateOf(WrapPhase.Pack) }
    var index by remember { mutableIntStateOf(0) }
    var openedPacks by rememberPreference(WeeklyWrapOpenedKey, "")

    when (phase) {
        WrapPhase.Pack -> PackStage(
            pack,
            onOpened = {
                // tearing the pack puts it in the collection
                openedPacks = WeeklyWrapCollection.withOpened(openedPacks, pack.weekStart)
                phase = WrapPhase.Cards
            },
        )
        WrapPhase.Cards -> CardStage(
            order = order,
            index = index,
            onNext = {
                if (index < order.lastIndex) index++ else phase = WrapPhase.Summary
            },
        )
        WrapPhase.Summary -> SummaryStage(pack, onDismiss)
    }
}

@Composable
private fun PackStage(pack: WeeklyWrapPack, onOpened: () -> Unit) {
    val tear = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val idle = rememberInfiniteTransition(label = "packIdle")
    val phase by idle.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "packWobble",
    )
    val wobble = if (tear.value == 0f) sin(phase * 2f * PI.toFloat()) * 1.6f else 0f

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.weekly_wrap_title), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(weekRangeText(pack), color = Color(0xFFB8B4D0), fontSize = 14.sp)
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            TearPack(
                tear = tear.value,
                modifier = Modifier
                    .fillMaxWidth(0.66f)
                    .aspectRatio(PackRatio)
                    .graphicsLayer { rotationZ = wobble }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (tear.value == 0f && !tear.isRunning) {
                            scope.launch {
                                tear.animateTo(1f, tween(750))
                                onOpened()
                            }
                        }
                    },
            )
        }
        Text(
            stringResource(R.string.weekly_wrap_tap_open),
            color = Color(0xFFB8B4D0),
            fontSize = 14.sp,
            modifier = Modifier.graphicsLayer { alpha = 1f - tear.value },
        )
        Spacer(Modifier.height(16.dp))
    }
}

/** the pack picture cut at its tear line, the top part flips away and the rest sinks and fades */
@Composable
private fun TearPack(tear: Float, modifier: Modifier) {
    val bitmap: ImageBitmap = ImageBitmap.imageResource(R.drawable.weekly_wrap_pack)
    Canvas(modifier = modifier) {
        val scale = size.width / bitmap.width
        val tearSrc = (bitmap.height * PackTearFraction).toInt()
        val capHeight = tearSrc * scale
        val bodySrcHeight = bitmap.height - tearSrc
        val width = size.width.toInt()

        translate(top = tear * size.height * 0.06f) {
            drawImage(
                image = bitmap,
                srcOffset = IntOffset(0, tearSrc),
                srcSize = IntSize(bitmap.width, bodySrcHeight),
                dstOffset = IntOffset(0, capHeight.toInt()),
                dstSize = IntSize(width, (bodySrcHeight * scale).toInt()),
                alpha = (1f - tear * tear).coerceIn(0f, 1f),
            )
        }
        withTransform({
            translate(top = -tear * size.height * 0.22f)
            rotate(degrees = -28f * tear, pivot = Offset(0f, capHeight))
        }) {
            drawImage(
                image = bitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(bitmap.width, tearSrc),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(width, capHeight.toInt()),
                alpha = (1f - tear).coerceIn(0f, 1f),
            )
        }
        // a flash that grows from the tear line
        if (tear > 0f) {
            drawCircle(
                color = Color.White.copy(alpha = (1f - tear) * 0.55f),
                radius = tear * size.width * 0.9f,
                center = Offset(size.width / 2f, capHeight),
            )
        }
    }
}

@Composable
private fun CardStage(order: List<WeeklyWrapCard>, index: Int, onNext: () -> Unit) {
    val card = order[index]
    val color = rarityColor(card.rarity)
    // one animation state per card: it comes in from below, then a tap turns it over
    val enter = remember(index) { Animatable(0f) }
    val flip = remember(index) { Animatable(0f) }
    val flash = remember(index) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    LaunchedEffect(index) { enter.animateTo(1f, tween(380)) }

    val flipped = flip.value >= 180f
    val hint = when {
        !flipped && flip.value == 0f -> stringResource(R.string.weekly_wrap_tap_flip)
        flipped && index < order.lastIndex -> stringResource(R.string.weekly_wrap_tap_next)
        flipped -> stringResource(R.string.weekly_wrap_tap_summary)
        else -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(color.copy(alpha = 0.10f + 0.04f * card.rarity.level), Color.Transparent),
                ),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (enter.value < 1f || flip.isRunning) return@clickable
                if (flip.value == 0f) {
                    scope.launch {
                        flip.animateTo(180f, tween(650))
                        if (card.rarity.level >= 7) {
                            flash.snapTo(0.7f)
                            flash.animateTo(0f, tween(600))
                        }
                    }
                } else {
                    onNext()
                }
            },
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "${order.size - index} / ${order.size}",
                color = Color(0xFFB8B4D0),
                fontSize = 14.sp,
            )
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // from Epic up the card glows in its own colour once it is turned over
                if (card.rarity.level >= 5) {
                    RarityEffects(
                        level = card.rarity.level,
                        color = color,
                        strength = ((flip.value - 90f) / 90f).coerceIn(0f, 1f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(CardW / CardH)
                            .graphicsLayer {
                                translationY = (1f - enter.value) * 420f
                                alpha = enter.value
                            },
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(CardW / CardH)
                        .graphicsLayer {
                            translationY = (1f - enter.value) * 420f
                            alpha = enter.value
                            rotationY = flip.value
                            cameraDistance = 14f * density
                        },
                ) {
                    if (flip.value <= 90f) {
                        Image(
                            painter = painterResource(R.drawable.weekly_wrap_back),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.FillBounds,
                        )
                    } else {
                        // the front is turned another half so it doesn't read mirrored
                        Box(modifier = Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) {
                            CardFront(card, color)
                        }
                    }
                }
                if (flash.value > 0f) {
                    Box(modifier = Modifier.fillMaxSize().background(color.copy(alpha = flash.value * 0.5f)))
                }
            }
            Text(text = hint, color = Color(0xFFB8B4D0), fontSize = 14.sp)
        }
    }
}

/** one finished card: the cover goes under the frame, the frame has a see-through window, and the words are drawn on top */
@Composable
internal fun CardFront(card: WeeklyWrapCard, accent: Color) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // dp per pixel of the 1024 x 1536 picture
        val s = maxWidth.value / CardW
        val darkText = card.rarity == WeeklyWrapRarity.Common
        val textColor = if (darkText) Color(0xFF1B1B1F) else Color.White

        Box(
            modifier = Modifier
                .offset((CoverX * s).dp, (CoverY * s).dp)
                .size((CoverW * s).dp, (CoverH * s).dp)
                .background(Color(0xFF1C1B26)),
            contentAlignment = Alignment.Center,
        ) {
            val url = card.song.thumbnailUrl
            if (!url.isNullOrEmpty()) {
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text("♪", color = Color(0xFF6D6A85), fontSize = (260 * s).sp)
            }
        }

        Image(
            painter = painterResource(frameFor(card.rarity)),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
        )

        // rank badge in the corner of the cover
        Box(
            modifier = Modifier
                .offset(((CoverX + 22f) * s).dp, ((CoverY + 22f) * s).dp)
                .clip(RoundedCornerShape((24 * s).dp))
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = (26 * s).dp, vertical = (8 * s).dp),
        ) {
            Text(
                text = "#${card.rank}",
                color = Color.White,
                fontSize = (58 * s).sp,
                fontWeight = FontWeight.Bold,
            )
        }

        Column(
            modifier = Modifier
                .offset((NameX * s).dp, (NameY * s).dp)
                .size((NameW * s).dp, (NameH * s).dp)
                .padding(horizontal = (18 * s).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = card.song.title,
                color = textColor,
                fontSize = (54 * s).sp,
                lineHeight = (60 * s).sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height((6 * s).dp))
            Text(
                text = card.song.artistName,
                color = textColor.copy(alpha = 0.85f),
                fontSize = (42 * s).sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .offset((PlateX * s).dp, (PlateY * s).dp)
                .size((PlateW * s).dp, (PlateH * s).dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.weekly_wrap_card_line, card.plays, rarityName(card.rarity)),
                color = if (darkText) Color(0xFF1B1B1F) else accent,
                fontSize = (44 * s).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Legendary and above: a bright band sweeps across the whole card
        if (card.rarity.level >= 7) {
            val sweep = rememberInfiniteTransition(label = "shimmer")
            val position by sweep.animateFloat(
                initialValue = -0.4f,
                targetValue = 1.4f,
                animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
                label = "shimmerPosition",
            )
            Canvas(
                modifier = Modifier
                    .offset((61 * s).dp, (79 * s).dp)
                    .size((902 * s).dp, (1315 * s).dp)
                    .clip(RoundedCornerShape((44 * s).dp)),
            ) {
                val band = size.width * 0.4f
                val start = Offset(position * size.width, 0f)
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.30f), Color.Transparent),
                        start = start,
                        end = Offset(start.x + band, band * 0.6f),
                    ),
                )
            }
        }
    }
}

@Composable
private fun SummaryStage(pack: WeeklyWrapPack, onDismiss: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.weekly_wrap_summary_title), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(weekRangeText(pack), color = Color(0xFFB8B4D0), fontSize = 14.sp)
        Spacer(Modifier.height(16.dp))
        pack.cards.sortedBy { it.rank }.forEach { card ->
            SummaryRow(card)
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onDismiss) { Text(stringResource(R.string.weekly_wrap_close)) }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SummaryRow(card: WeeklyWrapCard) {
    val color = rarityColor(card.rarity)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF14131F))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("#${card.rank}", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.width(40.dp))
        Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1C1B26))) {
            val url = card.song.thumbnailUrl
            if (!url.isNullOrEmpty()) {
                AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(card.song.title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(card.song.artistName, color = Color(0xFFB8B4D0), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(rarityName(card.rarity), color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.weekly_wrap_plays, card.plays), color = Color(0xFFB8B4D0), fontSize = 12.sp)
        }
    }
}

private fun frameFor(rarity: WeeklyWrapRarity): Int = when (rarity) {
    WeeklyWrapRarity.Common -> R.drawable.weekly_wrap_frame_common
    WeeklyWrapRarity.Uncommon -> R.drawable.weekly_wrap_frame_uncommon
    WeeklyWrapRarity.Rare -> R.drawable.weekly_wrap_frame_rare
    WeeklyWrapRarity.SuperRare -> R.drawable.weekly_wrap_frame_super_rare
    WeeklyWrapRarity.Epic -> R.drawable.weekly_wrap_frame_epic
    WeeklyWrapRarity.UltraRare -> R.drawable.weekly_wrap_frame_ultra_rare
    WeeklyWrapRarity.Legendary -> R.drawable.weekly_wrap_frame_legendary
    WeeklyWrapRarity.Mythic -> R.drawable.weekly_wrap_frame_mythic
    WeeklyWrapRarity.Celestial -> R.drawable.weekly_wrap_frame_celestial
}

@Composable
private fun rarityName(rarity: WeeklyWrapRarity): String = stringResource(
    when (rarity) {
        WeeklyWrapRarity.Common -> R.string.weekly_wrap_rarity_common
        WeeklyWrapRarity.Uncommon -> R.string.weekly_wrap_rarity_uncommon
        WeeklyWrapRarity.Rare -> R.string.weekly_wrap_rarity_rare
        WeeklyWrapRarity.SuperRare -> R.string.weekly_wrap_rarity_super_rare
        WeeklyWrapRarity.Epic -> R.string.weekly_wrap_rarity_epic
        WeeklyWrapRarity.UltraRare -> R.string.weekly_wrap_rarity_ultra_rare
        WeeklyWrapRarity.Legendary -> R.string.weekly_wrap_rarity_legendary
        WeeklyWrapRarity.Mythic -> R.string.weekly_wrap_rarity_mythic
        WeeklyWrapRarity.Celestial -> R.string.weekly_wrap_rarity_celestial
    },
)

/** the colour of a rarity, Mythic slowly runs through the rainbow */
@Composable
internal fun rarityColor(rarity: WeeklyWrapRarity): Color =
    if (rarity == WeeklyWrapRarity.Mythic) mythicColor() else fixedRarityColor(rarity)

@Composable
private fun mythicColor(): Color {
    val transition = rememberInfiniteTransition(label = "mythic")
    val hue by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Restart),
        label = "mythicHue",
    )
    return Color.hsv(hue, 0.6f, 1f)
}

private fun fixedRarityColor(rarity: WeeklyWrapRarity): Color = when (rarity) {
    WeeklyWrapRarity.Common -> Color(0xFFB0B0B8)
    WeeklyWrapRarity.Uncommon -> Color(0xFF4CD964)
    WeeklyWrapRarity.Rare -> Color(0xFF3D9BFF)
    WeeklyWrapRarity.SuperRare -> Color(0xFF22E4D0)
    WeeklyWrapRarity.Epic -> Color(0xFFB45CFF)
    WeeklyWrapRarity.UltraRare -> Color(0xFFFF3B4E)
    WeeklyWrapRarity.Legendary -> Color(0xFFFFC21A)
    WeeklyWrapRarity.Mythic -> Color(0xFFFF7BE5)
    WeeklyWrapRarity.Celestial -> Color(0xFFFFE9A8)
}

private class Spark(val x: Float, val speed: Float, val phase: Float, val radius: Float)

/**
 * The glow behind a card from Epic up, drawn in the rarity colour:
 * a pulsing aura, soft rings along the card edge and sparks floating up. The higher the rarity the more sparks and light.
 * [strength] 0..1 fades it in while the card turns over.
 */
@Composable
private fun RarityEffects(level: Int, color: Color, strength: Float, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "rarityGlow")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Restart),
        label = "rarityGlowTime",
    )
    val sparks = remember(level) {
        val count = 10 + (level - 5) * 6
        List(count) { i ->
            val random = Random(level * 1000 + i)
            // whole speeds only, so the loop restarts without a jump
            Spark(
                x = random.nextFloat() * 1.3f - 0.15f,
                speed = if (random.nextFloat() < 0.5f) 1f else 2f,
                phase = random.nextFloat(),
                radius = 0.004f + random.nextFloat() * 0.006f,
            )
        }
    }
    Canvas(modifier = modifier) {
        if (strength <= 0f) return@Canvas
        val pulse = 0.5f + 0.5f * sin(t * 2f * PI.toFloat())
        val w = size.width
        val h = size.height
        val center = Offset(w / 2f, h / 2f)

        // the aura
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = (0.30f + 0.06f * (level - 5)) * (0.7f + 0.3f * pulse) * strength), Color.Transparent),
                center = center,
                radius = w * 1.0f,
            ),
            radius = w * 1.0f,
            center = center,
        )
        // Celestial has a second, purple light drifting around the gold one
        if (level >= 9) {
            val angle = t * 2f * PI.toFloat()
            val drift = Offset(center.x + kotlin.math.cos(angle) * w * 0.25f, center.y + sin(angle) * h * 0.2f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFB45CFF).copy(alpha = 0.28f * strength), Color.Transparent),
                    center = drift,
                    radius = w * 0.7f,
                ),
                radius = w * 0.7f,
                center = drift,
            )
        }

        // rings of light along the card edge, brighter and wider for the higher ones
        val bodyLeft = w * 61f / CardW
        val bodyTop = h * 79f / CardH
        val bodyWidth = w * 902f / CardW
        val bodyHeight = h * 1315f / CardH
        val corner = w * 44f / CardW
        val step = w * 0.012f
        val base = (0.16f + 0.04f * (level - 5)) * (0.65f + 0.35f * pulse) * strength
        for (i in 1..9) {
            val grow = i * step
            drawRoundRect(
                color = color.copy(alpha = (base * (1f - i / 10f)).coerceIn(0f, 1f)),
                topLeft = Offset(bodyLeft - grow, bodyTop - grow),
                size = Size(bodyWidth + 2f * grow, bodyHeight + 2f * grow),
                cornerRadius = CornerRadius(corner + grow),
                style = Stroke(width = step * 1.4f),
            )
        }

        // sparks rising along the card
        for (spark in sparks) {
            val f = (t * spark.speed + spark.phase) % 1f
            val x = w * spark.x + sin((f + spark.phase) * 2f * PI.toFloat()) * w * 0.02f
            val y = h * (1.05f - 1.1f * f)
            val fade = sin(f * PI.toFloat()) * strength
            val r = w * spark.radius
            drawCircle(color = color.copy(alpha = 0.25f * fade), radius = r * 2.6f, center = Offset(x, y))
            drawCircle(color = Color.White.copy(alpha = 0.9f * fade), radius = r, center = Offset(x, y))
        }
    }
}
