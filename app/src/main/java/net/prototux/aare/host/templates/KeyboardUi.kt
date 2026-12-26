package net.prototux.aare.host.templates

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardCapslock
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.ui.car.ButtonsAtTheEnd
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.car.rotaryArea
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.ButtonText
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.buttonColors
import net.prototux.aare.ui.theme.buttonShape
import net.prototux.aare.ui.theme.buttonStyle

/** Layout of the on-screen keyboard: from InputSignInMethod.KEYBOARD_*, an app's text field, or text. */
internal enum class KeyboardMode { Text, Email, Web, Number, Phone }

/** The edit operations the keyboard produces. */
internal interface KeyboardSink {
    fun type(text: String)
    fun backspace()
    fun submit()
    fun hide()
}

private sealed interface Key {
    val weight: Float

    /** [behind]: what a long press offers. [hint]: the one of them that the key shows in its corner. */
    data class Char(val c: String, override val weight: Float = 1f, val behind: List<String> = emptyList(), val hint: String? = null) : Key
    data class Fn(val kind: FnKind, override val weight: Float) : Key
    data class Gap(override val weight: Float) : Key
}

private enum class FnKind { Shift, Backspace, Symbols, Letters, Language, Space, Submit, Hide }

private const val DIGITS = "1234567890"
private val SYMBOLS = listOf("@#&_-+()/", "*\"':;!?")
/** Between the two, where there is room for the digits above the letters: both pages are as high. */
private const val MORE_SYMBOLS = "=%$€~^\\|[]"
/** Behind a long press on a symbol. */
private val BEHIND_SYMBOLS = mapOf(
    '#' to "№$€£₴", '&' to "%§", '_' to "~", '-' to "–—", '+' to "=±", '(' to "[{<", ')' to "]}>", '/' to "\\|", '*' to "^°", '"' to "«»„“”", '\'' to "’`",
    '!' to "¡", '?' to "¿", '.' to "?!:/",
)

private fun symbol(c: Char, weight: Float = 1f) = BEHIND_SYMBOLS[c].orEmpty().map(Char::toString).let { Key.Char(c.toString(), weight, it, it.firstOrNull()) }

/** The size of the keys, and whether the digits have a row of their own above the letters. */
internal data class KeyRoom(val digits: Boolean, val key: Dp, val gap: Dp)

/** The keys for a keyboard [height] high at most and [width] wide: [wanted] high, or as high as they can be. */
internal fun keyRoom(width: Dp, height: Dp, wanted: Dp): KeyRoom {
    val gap = if (width < NARROW) 3.dp else 6.dp
    fun key(rows: Int) = (height - KEYS_PADDING * 2 - gap * (rows - 1)) / rows
    val digits = key(5) >= DIGITS_FROM
    return KeyRoom(digits, key(if (digits) 5 else 4).coerceIn(minOf(MIN_KEY, wanted), wanted), gap)
}

private val KEYS_PADDING = 8.dp
private val NARROW = 480.dp
/** Wider, and a word is a journey. */
private val MAX_KEYBOARD = 1100.dp
private val MAX_NUMBERS = 560.dp
private val MIN_KEY = 38.dp
/** Keys this high at least leave room for a row of digits. */
private val DIGITS_FROM = 48.dp

private fun numbers(phone: Boolean): List<List<Key>> = listOf(
    listOf(Key.Char("1"), Key.Char("2"), Key.Char("3"), Key.Fn(FnKind.Backspace, 1f)),
    listOf(Key.Char("4"), Key.Char("5"), Key.Char("6"), Key.Fn(FnKind.Submit, 1f)),
    listOf(Key.Char("7"), Key.Char("8"), Key.Char("9"), Key.Fn(FnKind.Hide, 1f)),
    if (phone) listOf(Key.Char("+"), Key.Char("0"), Key.Char("#", behind = listOf("*"), hint = "*"), Key.Gap(1f))
    else listOf(Key.Char(".", behind = listOf(","), hint = ","), Key.Char("0"), Key.Char("-"), Key.Gap(1f)),
)

/** The rows of a keyboard with letters. All are as wide as the longest row of [layout]'s letters. */
private fun letters(layout: KeyboardLayout, mode: KeyboardMode, digits: Boolean, symbols: Boolean, languages: Boolean): List<List<Key>> {
    val n = if (symbols) DIGITS.length else layout.rows.maxOf { it.length }
    fun centered(keys: List<Key>): List<Key> = ((n - keys.size) / 2f).let { if (it <= 0f) keys else listOf(Key.Gap(it)) + keys + Key.Gap(it) }
    /** [turn]: the key at the start of the last row, over the one that goes to the other page. */
    fun page(rows: List<List<Key>>, turn: Key.Fn?): List<List<Key>> {
        val side = ((n - rows.last().size) / 2f).coerceAtLeast(1.25f)
        val last = listOf(turn?.copy(weight = side) ?: Key.Gap(side / 2)) + rows.last() + Key.Fn(FnKind.Backspace, if (turn == null) side * 1.5f else side)
        return rows.dropLast(1).map(::centered) + listOf(last)
    }
    val row = DIGITS.map { Key.Char(it.toString()) as Key }
    val keys = if (symbols) {
        listOf(row) + page((listOf(SYMBOLS[0]) + (if (digits) listOf(MORE_SYMBOLS) else emptyList()) + SYMBOLS[1]).map { r -> r.map { symbol(it) } }, null)
    } else {
        val own = layout.rows.map { r -> r.map { c -> Key.Char(c.toString(), behind = layout.behind(c).map(Char::toString), hint = layout.hint(c)?.toString()) } }
        // A script without capitals has no Shift.
        (if (digits) listOf(row) else emptyList()) + page(own, Key.Fn(FnKind.Shift, 1f).takeIf { layout.rows.any { layout.upper(it) != it } })
    }
    val mark = when (mode) {
        KeyboardMode.Email -> Key.Char("@")
        KeyboardMode.Web -> Key.Char("/", behind = listOf(":", "-", "_", "?", "="))
        else -> layout.marks.map(Char::toString).let { Key.Char(it.first(), behind = it.drop(1)) }
    }
    val before = listOfNotNull(Key.Fn(if (symbols) FnKind.Letters else FnKind.Symbols, 1.5f), Key.Fn(FnKind.Language, 1f).takeIf { languages }, mark)
    val after = listOfNotNull(Key.Char(".com").takeIf { mode == KeyboardMode.Email || mode == KeyboardMode.Web }, symbol('.').copy(hint = null), Key.Fn(FnKind.Hide, 1f), Key.Fn(FnKind.Submit, 1.5f))
    val space = Key.Fn(FnKind.Space, (n - (before + after).map { it.weight }.sum()).coerceAtLeast(2f))
    return keys + listOf(before + space + after)
}

/**
 * A car-sized on-screen keyboard. The car's screen is drawn on a virtual display streamed to the car, where the
 * phone's keyboard can't appear, so text entry needs its own.
 *
 * It has the letters of the driver's languages ([KeyboardLanguages]), changed with a key, and takes [share] of the height
 * it is given at most: the row of digits goes first, then the keys get smaller. Accented letters, and more symbols, are
 * behind a long press: the only one is typed at once, several take the place of the top row until one is chosen.
 */
@Composable
internal fun CarKeyboard(
    mode: KeyboardMode,
    sink: KeyboardSink,
    submitIcon: ImageVector,
    modifier: Modifier = Modifier,
    keyHeight: Dp = 58.dp,
    share: Float = 0.5f,
    /** Only Latin letters will do, to begin with (an address, a password). */
    latin: Boolean = false,
    submitEnabled: Boolean = true,
    /** So much below the keys is under something else (the bar): the keyboard's own ground, not what is behind it. */
    floor: Dp = 0.dp,
) {
    val context = LocalContext.current
    val languages = remember { KeyboardLanguages(context) }
    val onlyLatin = latin || mode == KeyboardMode.Email || mode == KeyboardMode.Web
    var layout by remember(onlyLatin) { mutableStateOf(languages.first(onlyLatin)) }
    var symbols by remember(mode) { mutableStateOf(false) }
    var shift by remember { mutableStateOf(false) }
    /** What a long press brought up. */
    var choice by remember(mode, layout, symbols) { mutableStateOf(emptyList<String>()) }
    val numbers = mode == KeyboardMode.Number || mode == KeyboardMode.Phone
    val scheme = MaterialTheme.colorScheme
    ButtonsAtTheEnd()
    fun type(text: String) {
        sink.type(text)
        shift = false
        choice = emptyList()
    }
    // Keys stay where they are for a driver whose own language is written from the right.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            // A grid: tilts move key to key, see rotaryArea.
            modifier.rotaryArea(tiltWithin = true).fillMaxWidth().background(scheme.surfaceContainerLow).padding(bottom = floor),
            contentAlignment = Alignment.TopCenter,
        ) {
            val width = maxWidth.coerceAtMost(if (numbers) MAX_NUMBERS else MAX_KEYBOARD)
            val room = keyRoom(width, maxHeight * share, keyHeight)
            val rows = remember(mode, layout, room.digits, symbols) {
                if (numbers) numbers(mode == KeyboardMode.Phone) else letters(layout, mode, room.digits, symbols, languages.all.size > 1)
            }
            // By the narrowest keys: those of the longest row.
            val key = (width - KEYS_PADDING * 2) / rows.maxOf { r -> r.map { it.weight }.sum() } - room.gap
            val text = MaterialTheme.typography.run { if (key < 34.dp || room.key < 42.dp) titleMedium else headlineSmall }
            // A tap between two keys is for the nearer one.
            val touch = LocalViewConfiguration.current
            val reach = DpSize(key + room.gap * 2, room.key + room.gap * 2)
            CompositionLocalProvider(LocalViewConfiguration provides remember(touch, reach) { Reaching(touch, reach) }) {
                Column(Modifier.width(width).padding(KEYS_PADDING), verticalArrangement = Arrangement.spacedBy(room.gap)) {
                    rows.forEachIndexed { i, row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(room.gap)) {
                            if (i == 0 && choice.isNotEmpty()) choice.forEach { c ->
                                KeyCap(Modifier.weight(1f).height(room.key), scheme.primaryContainer, onClick = { type(c) }) { KeyText(c, text, scheme.onPrimaryContainer) }
                            } else row.forEach { key ->
                                val m = Modifier.weight(key.weight).height(room.key)
                                when (key) {
                                    is Key.Gap -> Spacer(m)
                                    is Key.Char -> {
                                        fun cased(c: String) = if (shift && !symbols) layout.upper(c) else c
                                        val behind = key.behind.map(::cased)
                                        val more: (() -> Unit)? = if (behind.isEmpty()) null else ({ if (behind.size == 1) type(behind.first()) else choice = behind })
                                        KeyCap(m, scheme.surfaceContainerHighest, onLongClick = more, onClick = { type(cased(key.c)) }) {
                                            KeyText(cased(key.c), text, scheme.onSurface)
                                            key.hint?.let {
                                                Text(cased(it), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 1,
                                                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 6.dp))
                                            }
                                        }
                                    }
                                    is Key.Fn -> FnKey(key.kind, m, shift, layout.name.takeIf { languages.all.size > 1 && key.kind == FnKind.Space }, submitIcon, submitEnabled) {
                                        choice = emptyList()
                                        when (key.kind) {
                                            FnKind.Shift -> shift = !shift
                                            FnKind.Backspace -> sink.backspace()
                                            FnKind.Symbols -> symbols = true
                                            FnKind.Letters -> symbols = false
                                            FnKind.Language -> { layout = languages.next(layout); symbols = false }
                                            FnKind.Space -> sink.type(" ")
                                            FnKind.Submit -> sink.submit()
                                            FnKind.Hide -> sink.hide()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** [now], with touches of anything smaller than [reach] taken from as far around it. */
private class Reaching(now: ViewConfiguration, reach: DpSize) : ViewConfiguration by now {
    override val minimumTouchTargetSize = reach
}

@Composable
private fun KeyText(text: String, style: TextStyle, color: Color) =
    Text(text, style = buttonStyle(style), color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)

@Composable
private fun FnKey(kind: FnKind, modifier: Modifier, shift: Boolean, language: String?, submitIcon: ImageVector, submitEnabled: Boolean, onPress: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when {
        kind == FnKind.Submit && submitEnabled -> scheme.primary to scheme.onPrimary
        kind == FnKind.Shift && shift -> buttonColors(solid = true, scheme.primaryContainer, scheme.onPrimaryContainer)
        else -> scheme.surfaceContainerHigh to scheme.onSurface
    }
    val content: @Composable BoxScope.() -> Unit = {
        when {
            kind == FnKind.Symbols -> ButtonText(stringResource(R.string.kbd_symbols_label), MaterialTheme.typography.labelLarge, fg)
            kind == FnKind.Letters -> ButtonText(stringResource(R.string.kbd_letters_label), MaterialTheme.typography.labelLarge, fg)
            language != null -> Text(language, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else -> ButtonIcon(fnIcon(kind, submitIcon), if (kind == FnKind.Language) stringResource(R.string.kbd_language) else null, tint = fg, modifier = Modifier.size(30.dp))
        }
    }
    if (kind == FnKind.Backspace) HeldKey(modifier, bg, onPress, content)
    else KeyCap(modifier, bg, enabled = kind != FnKind.Submit || submitEnabled, onClick = onPress, content = content)
}

private fun fnIcon(kind: FnKind, submit: ImageVector): ImageVector = when (kind) {
    FnKind.Shift -> Icons.Rounded.KeyboardCapslock
    FnKind.Backspace -> Icons.AutoMirrored.Rounded.Backspace
    FnKind.Language -> Icons.Rounded.Language
    FnKind.Space -> Icons.Rounded.SpaceBar
    FnKind.Submit -> submit
    FnKind.Hide -> Icons.Rounded.KeyboardHide
    else -> Icons.AutoMirrored.Rounded.KeyboardReturn
}

/** A key that goes on while it is held, which clears a field without a key for that. */
@Composable
private fun HeldKey(modifier: Modifier, bg: Color, onPress: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val presses = remember { MutableInteractionSource() }
    val pressed by presses.collectIsPressedAsState()
    val press by rememberUpdatedState(onPress)
    var went by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        went = false
        delay(HOLD_MS)
        went = true
        while (true) {
            press()
            delay(REPEAT_MS)
        }
    }
    // The finger that goes up after a hold is not one press more.
    KeyCap(modifier, bg, presses = presses, onClick = { if (!went) press() }, content = content)
}

private const val HOLD_MS = 450L
private const val REPEAT_MS = 70L

@Composable
private fun KeyCap(
    modifier: Modifier,
    bg: Color,
    enabled: Boolean = true,
    presses: MutableInteractionSource? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier.clip(MaterialTheme.shapes.small).background(bg)
            .carClickable(MaterialTheme.shapes.small, enabled = enabled, onLongClick = onLongClick, presses = presses, onClick = onClick),
        contentAlignment = Alignment.Center, content = content,
    )
}

/**
 * A read-only text field look: the text (or hint), a blinking caret while the keyboard is open,
 * and a clear button. Tapping it asks for the keyboard via [onFocus].
 */
@Composable
internal fun CarTextField(
    value: String,
    hint: String,
    editing: Boolean,
    onFocus: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = Icons.Rounded.Search,
    password: Boolean = false,
    error: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val d = LocalCarDimens.current
    // animate only while editing: the car display is a video stream, idle frames are free
    val caretAlpha = if (editing) {
        rememberInfiniteTransition(label = "caret").animateFloat(
            initialValue = 1f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(tween(530), RepeatMode.Reverse),
            label = "caret",
        )
    } else null
    val border = when {
        error -> scheme.error
        editing -> scheme.primary
        else -> Color.Transparent
    }
    val shape = buttonShape(LocalCarTheme.current.controlShape)
    Row(
        // Drawn over the fill: under it, a see-through one of the glass themes let all of it shine through.
        modifier.height(d.touchTarget - 4.dp).padding(2.dp).clip(shape).background(scheme.surfaceContainerHigh).border(2.dp, border, shape)
            .carClickable(shape, onClick = onFocus).padding(start = 22.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            ButtonIcon(leadingIcon, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(14.dp))
        }
        val shown = if (password) "•".repeat(value.length) else value
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (shown.isEmpty() && !editing) {
                Text(hint, style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(
                    shown,
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    // Of a long text, the end that is being typed.
                    softWrap = false,
                    overflow = if (editing) TextOverflow.StartEllipsis else TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (editing) Box(Modifier.padding(start = 2.dp).width(3.dp).height(30.dp).graphicsLayer { alpha = caretAlpha?.value ?: 1f }.background(scheme.primary))
                if (shown.isEmpty()) {
                    Text(hint, style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        if (value.isNotEmpty()) {
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(percent = 50))
                    .carClickable(CircleShape, onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                ButtonIcon(Icons.Rounded.Close, stringResource(R.string.common_clear), tint = scheme.onSurfaceVariant, modifier = Modifier.size(28.dp))
            }
        }
    }
}
