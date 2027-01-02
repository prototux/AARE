package net.prototux.aare.ui.car

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.delay

/** A month as a calendar page: [blanks] empty places before the 1st in its week, then [days] days. */
internal data class MonthPage(val blanks: Int, val days: Int) {
    val weeks: Int get() = (blanks + days + 6) / 7

    /** The day in [column] (0 to 6) of [week], or null in an empty place. */
    fun day(week: Int, column: Int): Int? = (week * 7 + column - blanks + 1).takeIf { it in 1..days }
}

/** The page of [date]'s month, its weeks starting on [firstDay] (a [Calendar.DAY_OF_WEEK] value). */
internal fun monthPage(date: Calendar, firstDay: Int = date.firstDayOfWeek): MonthPage {
    val first = (date.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
    return MonthPage((first.get(Calendar.DAY_OF_WEEK) - firstDay).mod(7), date.getActualMaximum(Calendar.DAY_OF_MONTH))
}

/** This month's calendar page with today marked: only the date, no events, so it needs no permission. */
@Composable
internal fun MonthCard(modifier: Modifier) = Card(modifier) {
    // Looked at every minute, as the clock is, so a corrected time or time zone shows too; drawn again only on a new day.
    val today by produceState(dayStart()) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000 + 5)
            value = dayStart()
        }
    }
    val locale = Locale.getDefault()
    val date = remember(today) { Calendar.getInstance().apply { timeInMillis = today } }
    val page = remember(today, locale) { monthPage(date) }
    val month = remember(today, locale) { DateFormat.format("LLLL", date).toString().replaceFirstChar { it.titlecase(locale) } }
    val heading = skinCase(month)
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().padding(cardPadding(12.dp)), contentAlignment = Alignment.Center) {
        // The name and the weekdays take about two rows more.
        val row = minOf(maxHeight / (page.weeks + 2.1f), maxWidth / 7, 64.dp)
        if (row < 20.dp) {
            // Too small for a page that reads well from the driver's seat: only today.
            val size = minOf(maxHeight * 0.5f, maxWidth * 0.4f)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Label(number(date.get(Calendar.DAY_OF_MONTH), locale), size, scheme.primary, FontWeight.SemiBold)
                Label(heading, (size * 0.4f).coerceIn(11.dp, 24.dp), scheme.onSurface)
            }
            return@BoxWithConstraints
        }
        val text = row * 0.54f
        val weekdays = remember(today, locale) {
            val format = SimpleDateFormat("ccccc", locale)
            val day = (date.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -(get(Calendar.DAY_OF_WEEK) - firstDayOfWeek).mod(7)) }
            List(7) { format.format(day.time).also { day.add(Calendar.DAY_OF_MONTH, 1) } }
        }
        // In a wide, low place the days stay together.
        Column(Modifier.widthIn(max = row * 7 * 1.8f).fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Box(Modifier.fillMaxWidth().height(row * 1.25f), contentAlignment = Alignment.Center) { Label(heading, row * 0.72f, scheme.primary, FontWeight.SemiBold) }
            Row(Modifier.fillMaxWidth().height(row * 0.85f)) {
                weekdays.forEach { Box(Modifier.weight(1f).height(row * 0.85f), contentAlignment = Alignment.Center) { Label(it, text * 0.88f, scheme.onSurfaceVariant) } }
            }
            repeat(page.weeks) { week ->
                Row(Modifier.fillMaxWidth().height(row)) {
                    repeat(7) { column ->
                        Box(Modifier.weight(1f).height(row), contentAlignment = Alignment.Center) {
                            val day = page.day(week, column) ?: return@Box
                            val now = day == date.get(Calendar.DAY_OF_MONTH)
                            if (now) Box(Modifier.size(row * 0.96f).background(scheme.primary, CircleShape))
                            Label(number(day, locale), text, if (now) scheme.onPrimary else scheme.onSurface, if (now) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }
        }
    }
}

/** Text [size] high whatever the font size setting: it has to fit its place on the page. */
@Composable
private fun Label(text: String, size: Dp, color: Color, weight: FontWeight = FontWeight.Normal) {
    val sp = with(LocalDensity.current) { size.toSp() }
    Text(text, style = TextStyle(fontSize = sp, lineHeight = sp * 1.15f, fontWeight = weight), color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

private fun number(n: Int, locale: Locale): String = String.format(locale, "%d", n)

private fun dayStart(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis
