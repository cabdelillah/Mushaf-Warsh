package com.mushaf.android.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.mushaf.android.data.ReciterPhotos
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.semantics.selected
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mushaf.android.audio.RecitationController
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.domain.Reciter
import com.mushaf.shared.data.Reciters
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max


/** The labels of [RecitationController.scopes], in order. */
private val ScopeLabels = listOf("المصحف", "السورة", "الصفحة", "الجزء", "الحزب", "الربع", "الثمن")
private val ScopeEnds = ScopeLabels.map { "حتى نهاية $it" }

private const val MAX_REPEAT = 50

/**
 * Everything about listening, in one compact sheet: what's playing (with its controls and how far
 * through the repeats it is), who recites, how far it runs, and how many times each āyah and the
 * whole passage repeat. Changes apply as you make them — while reciting, it carries on from the
 * same āyah.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecitationSheet(
    sdk: MushafSdk,
    recitation: RecitationController,
    onStartPage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val reciterId by recitation.reciterId.collectAsState()
    val scopeIndex by recitation.scopeIndex.collectAsState()
    val repeatEach by recitation.repeatEach.collectAsState()
    val rounds by recitation.rounds.collectAsState()
    val playing by recitation.playing.collectAsState()
    val paused by recitation.isPaused.collectAsState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.sheet,
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(36.dp, 4.dp).clip(CircleShape).background(Palette.muted.copy(alpha = 0.35f)))
        },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text("التلاوة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Palette.ink)
                Text(summary(repeatEach, rounds, scopeIndex), style = MaterialTheme.typography.bodySmall, color = Palette.muted)
            }

            AnimatedVisibility(playing != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                playing?.let { NowPlaying(sdk, recitation, it, paused, repeatEach, rounds) }
            }

            // Three sections, each under a small heading: who, how far, how many times.
            Section("القارئ") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    items(recitation.reciters, key = { it.id }) { r ->
                        ReciterCard(r, r.id == reciterId) { recitation.setReciter(r.id) }
                    }
                }
            }

            Section("حتى نهاية") {
                ScopeBar(scopeIndex, recitation::setScope, Modifier.padding(horizontal = 20.dp))
            }

            Section("التكرار") {
                Column(
                    Modifier.padding(horizontal = 20.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp)).background(Palette.tint.copy(alpha = 0.6f)),
                ) {
                    Counter("كل آية", repeatEach, onChange = recitation::setRepeatEach)
                    HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = Palette.muted.copy(alpha = 0.18f))
                    Counter("المقطع كاملًا", rounds, endless = rounds == 0, onChange = recitation::setRounds) {
                        EndlessToggle(rounds == 0) { recitation.setRounds(if (rounds == 0) 1 else 0) }
                    }
                }
            }

            if (playing == null) {
                Button(
                    onClick = { onStartPage(); onDismiss() },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Green),
                ) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text("استمع من أول الصفحة")
                }
            }
        }
    }
}

/** "Each āyah 3 times, the passage twice, to the end of the sūrah." */
/** A small heading over a part of the sheet. */
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Palette.muted,
            modifier = Modifier.padding(horizontal = 22.dp),
        )
        content()
    }
}

/**
 * How far a recitation runs, in one even bar: all seven choices the same width, and the chosen one
 * on a green capsule that slides to it.
 */
@Composable
private fun ScopeBar(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Palette.tint.copy(alpha = 0.6f)).padding(3.dp),
    ) {
        val slot = maxWidth / ScopeLabels.size
        val at by animateDpAsState(slot * selected, spring(dampingRatio = 0.8f, stiffness = 500f), label = "scope")
        // `offset` follows the layout's direction: in Arabic the first choice is on the right.
        Box(Modifier.offset(x = at).width(slot).height(38.dp).clip(RoundedCornerShape(50)).background(Green))
        Row(Modifier.fillMaxWidth()) {
            ScopeLabels.forEachIndexed { i, label ->
                val on = i == selected
                Box(
                    Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(50))
                        .clickable { onSelect(i) }
                        .semantics { this.selected = on },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label, maxLines = 1, softWrap = false,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        color = if (on) Gold else Palette.ink,
                    )
                }
            }
        }
    }
}

private fun summary(repeatEach: Int, rounds: Int, scope: Int): String {
    val each = if (repeatEach == 1) "كل آية مرة واحدة" else "كل آية ${timesLabel(repeatEach)}"
    val passage = when (rounds) {
        0 -> "ويُعاد المقطع بلا توقف"
        1 -> null
        else -> "ويُعاد المقطع ${timesLabel(rounds)}"
    }
    return listOfNotNull(each, passage, ScopeEnds[scope]).joinToString("، ")
}

/**
 * The chosen reciter, followed: a change (in the sheet or the settings) redraws whatever shows it —
 * [RecitationController.reciter] alone is a plain read and would keep showing the old one.
 */
@Composable
fun RecitationController.shownReciter(): Reciter {
    val id by reciterId.collectAsState()
    return remember(id) { Reciters.byId(id) }
}

/** What's reciting now, in one slim strip: the āyah, the reciter, the repeats, and the controls. */
@Composable
private fun NowPlaying(
    sdk: MushafSdk,
    recitation: RecitationController,
    now: RecitationController.Playing,
    paused: Boolean,
    repeatEach: Int,
    rounds: Int,
) {
    val surahName = remember(now.surah) { sdk.surahs().firstOrNull { it.number == now.surah }?.nameArabic ?: "" }
    val reciter = recitation.shownReciter()
    val progress = listOfNotNull(
        if (repeatEach > 1) "التكرار ${numeral(now.repeat)}/${numeral(repeatEach)}" else null,
        when (rounds) {
            0 -> "الدورة ${numeral(now.round)} · ∞"
            1 -> null
            else -> "الدورة ${numeral(now.round)}/${numeral(rounds)}"
        },
    ).joinToString(" · ")
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF0E5A44), Green)))
            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReciterAvatar(reciter, 38.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "سورة $surahName · ${numeral(now.ayah)}",
                color = Color.White, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                progress.ifEmpty { reciter.nameArabic },
                color = if (progress.isEmpty()) Color.White.copy(alpha = 0.7f) else Gold,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
        Ltr {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val onGreen = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
                IconButton(onClick = recitation::stop, colors = onGreen, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Stop, "إيقاف التلاوة", Modifier.size(20.dp))
                }
                IconButton(onClick = recitation::previous, colors = onGreen, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.SkipPrevious, "الآية السابقة")
                }
                FilledIconButton(
                    onClick = recitation::togglePause,
                    modifier = Modifier.size(42.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Gold, contentColor = Green),
                ) {
                    Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (paused) "استمرار" else "إيقاف مؤقت")
                }
                IconButton(onClick = recitation::next, colors = onGreen, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.SkipNext, "الآية التالية")
                }
            }
        }
    }
}

/** A reciter to pick: their monogram, ringed when chosen, and their name. */
@Composable
internal fun ReciterCard(reciter: Reciter, selected: Boolean, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (selected) 1f else 0.9f, spring(dampingRatio = 0.55f, stiffness = 400f), label = "scale")
    val ring by animateColorAsState(if (selected) Palette.accent else Color.Transparent, label = "ring")
    Column(
        Modifier
            .width(72.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.scale(scale)) {
            Box(Modifier.border(2.5.dp, ring, CircleShape).padding(3.dp)) { ReciterAvatar(reciter, 46.dp) }
            if (selected) {
                Box(
                    Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp)
                        .size(20.dp).clip(CircleShape).background(Gold).border(2.dp, Palette.sheet, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Check, null, tint = Green, modifier = Modifier.size(12.dp)) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            reciter.nameArabic,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Palette.ink else Palette.muted,
            textAlign = TextAlign.Center,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 14.sp,
        )
    }
}

/**
 * A reciter's portrait in a circle, centred on the face — or, until it loads or if there is none,
 * their initial (from the family name, without its "al-") on their own colours.
 */
@Composable
fun ReciterAvatar(reciter: Reciter, size: Dp) {
    val context = LocalContext.current
    val version by ReciterPhotos.version.collectAsState()
    val photo = remember(reciter.id, version) { ReciterPhotos.get(reciter) }
    LaunchedEffect(reciter.id) { ReciterPhotos.want(context, reciter) }
    val colors = MonogramColors[(reciter.id.hashCode() and 0x7FFFFFFF) % MonogramColors.size]
    Box(
        Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            val faceY = reciter.photo?.faceY ?: 0.4f
            // A tall photo is cropped to a square: slide that square to centre the face.
            val bias = if (photo.height > photo.width) {
                (2f * (faceY * photo.height - photo.width / 2f) / (photo.height - photo.width) - 1f).coerceIn(-1f, 1f)
            } else 0f
            Image(
                photo, reciter.nameArabic,
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0f, bias),
                modifier = Modifier.matchParentSize(),
            )
        } else {
            val initial = reciter.nameArabic.split(' ').last().removePrefix("ال").take(1)
            Text(initial, color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold)
        }
    }
}

private val MonogramColors = listOf(
    listOf(Color(0xFF1F7A5C), Color(0xFF0B4A38)),
    listOf(Color(0xFFC9A04A), Color(0xFF8C6A22)),
    listOf(Color(0xFF2D6E8E), Color(0xFF173F55)),
    listOf(Color(0xFF8E4A5A), Color(0xFF5A2634)),
    listOf(Color(0xFF5C6E2D), Color(0xFF34421A)),
    listOf(Color(0xFF6A4C93), Color(0xFF3D2A5C)),
)

/**
 * A count from 1 to [MAX_REPEAT]: its title, then − / the number, rolling as it changes / +.
 * Holding − or + keeps counting, faster the longer it's held. [endless] shows ∞ (+ then starts
 * counting again from one). [extra] sits beside the title.
 */
@Composable
private fun Counter(
    title: String,
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    endless: Boolean = false,
    extra: @Composable () -> Unit = {},
) {
    val range = 1..MAX_REPEAT
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = Palette.ink, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        extra()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Step(Icons.Filled.Remove, "أقل", enabled = !endless && value > range.first) {
                onChange((value - 1).coerceIn(range))
            }
            Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = if (endless) -1 else value,
                    transitionSpec = {
                        val up = targetState > initialState
                        (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith
                            (slideOutVertically { if (up) -it else it } + fadeOut())
                    },
                    label = "count",
                ) { n ->
                    Text(if (n < 0) "∞" else numeral(n), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.accent)
                }
            }
            Step(Icons.Filled.Add, "أكثر", enabled = endless || value < range.last) {
                onChange(if (endless) range.first else (value + 1).coerceIn(range))
            }
        }
    }
}

/** − or + in a [Counter]: one step per tap, repeating while held. */
@Composable
private fun Step(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onStep: () -> Unit) {
    val step by rememberUpdatedState(onStep)
    val haptics = LocalHapticFeedback.current
    Box(
        Modifier
            .size(36.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(CircleShape)
            .background(Palette.raised)
            .semantics {
                contentDescription = label
                role = Role.Button
                if (enabled) onClick { step(); true }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                coroutineScope {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        val repeating = launch {
                            step()
                            delay(420)
                            var pause = 140L
                            while (isActive) {
                                step()
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                delay(pause)
                                pause = max(45L, pause - 15)
                            }
                        }
                        waitForUpOrCancellation()
                        repeating.cancel()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Palette.accent, modifier = Modifier.size(20.dp)) }
}

/** ∞: repeat the passage without stopping. */
@Composable
private fun EndlessToggle(on: Boolean, onToggle: () -> Unit) {
    val background by animateColorAsState(if (on) Green else Palette.raised, label = "endless")
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onToggle)
            .semantics { contentDescription = "بلا توقف" },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.AllInclusive, null, tint = if (on) Gold else Palette.accent, modifier = Modifier.size(18.dp)) }
}
