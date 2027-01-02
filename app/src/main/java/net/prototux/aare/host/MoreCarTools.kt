package net.prototux.aare.host

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.car.Calls
import net.prototux.aare.car.DashboardInfo
import net.prototux.aare.car.NextEvent
import net.prototux.aare.media.MediaApp
import net.prototux.aare.media.SearchPlay
import net.prototux.aare.notify.AppNotice
import net.prototux.aare.notify.CarNotificationListener
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The car tools that have to wait for something: a player, the contacts, the calendar. See [CarTools]. */
internal object MoreCarTools {
    /** How long a call waits for the driver's tap: the assistant says first that there is one to make. */
    private const val CALL_QUESTION_MS = 15_000L
    private const val AGENDA_EVENTS = 5

    suspend fun play(rt: CarRuntime, query: String, appName: String): JSONObject {
        if (query.isBlank()) return CarTools.error("what should it play?")
        val app = player(rt, appName) ?: return CarTools.error(
            if (appName.isBlank()) "no music app is in use, ask which one" else "no music app called \"$appName\"; music apps: " + players(rt).joinToString { it.label },
            "no_player")
        return when (val r = rt.media.playSearch(app, query.trim())) {
            is SearchPlay.Plays -> JSONObject().put("ok", true).put("app", app.label).put("title", r.info.title).put("artist", r.info.artist)
            SearchPlay.NothingFound -> CarTools.error("${app.label} found nothing to play for \"$query\"", "nothing_found")
            SearchPlay.CantSearch -> CarTools.error("${app.label} can't be searched from the car; car_open shows it on the car screen", "cant_search")
            SearchPlay.NotConnected -> CarTools.error("${app.label} doesn't answer", "not_connected")
            SearchPlay.InCall -> CarTools.error("there is a call", "in_call")
        }
    }

    /** The music apps the car shows. */
    private fun players(rt: CarRuntime): List<MediaApp> {
        val hidden = Settings(rt.context).apps.hiddenApps
        return rt.media.apps.value.filter { it.packageName !in hidden }
    }

    /** The one called [name], or without a name the one in use, else the one the music card starts. */
    private fun player(rt: CarRuntime, name: String): MediaApp? {
        val all = players(rt)
        if (name.isNotBlank()) return CarTools.matches(all, name) { it.label }.firstOrNull()
        val inUse = rt.media.playback.value?.packageName
        return all.firstOrNull { it.packageName == inUse } ?: rt.media.startWith() ?: all.singleOrNull()
    }

    suspend fun call(rt: CarRuntime, name: String, number: String, type: String): JSONObject {
        val context = rt.context
        if (name.isBlank() && number.isBlank()) return CarTools.error("call whom?")
        if (!granted(context, Manifest.permission.CALL_PHONE))
            return CarTools.error("AARE may not make calls: the phone permission is missing", "no_permission")
        if (Calls.state(context) != TelephonyManager.CALL_STATE_IDLE)
            return CarTools.error("there is a call already", "in_call")
        if (number.isNotBlank()) {
            val n = dialable(number) ?: return CarTools.error("\"$number\" is no phone number", "bad_number")
            return ask(rt, n, name = null, said = name.trim().ifEmpty { null })
        }
        if (!granted(context, Manifest.permission.READ_CONTACTS)) return CarTools.error("AARE may not read the contacts, ask for the number", "no_permission")
        val found = withContext(Dispatchers.IO) { ContactNumbers.find(context, name.trim()) }
        return when (val pick = pickNumber(found, name, type)) {
            is NumberPick.One -> ask(rt, pick.number, pick.name)
            is NumberPick.WhichContact -> CarTools.error("several contacts match \"$name\", ask which one, then call again with the full name", "several")
                .put("choices", JSONArray(pick.names))
            is NumberPick.WhichNumber -> CarTools.error("${pick.name} has several numbers, ask which one, then call again with its type", "several_numbers")
                .put("name", pick.name).put("choices", JSONArray(pick.labels))
            NumberPick.None -> CarTools.error("no contact called \"$name\" with a phone number", "not_found")
        }
    }

    /** The driver's tap makes the call, whatever the assistant was told. */
    private fun ask(rt: CarRuntime, number: String, name: String?, said: String? = null): JSONObject {
        DiagLog.add("assistant: a call, asking the driver")
        rt.askToCall(number, name, by = assistantName(rt.context), durationMs = CALL_QUESTION_MS, said = said)
        return CarTools.ok("the car screen asks whether to call ${name ?: said ?: number}; nothing is dialled until the driver taps Call")
            .put("waiting", true).put("name", name ?: said ?: number)
    }

    private fun granted(context: Context, permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun assistantName(context: Context): String {
        val pkg = Assistants.authorized(context, Settings(context).assistant.assistantPackage)
        return pkg?.let { Assistants.label(context, it) } ?: context.getString(R.string.notif_assistant_title)
    }

    suspend fun agenda(rt: CarRuntime): JSONObject {
        if (!granted(rt.context, Manifest.permission.READ_CALENDAR))
            return CarTools.error("AARE may not read the calendar", "no_permission")
        val events = withContext(Dispatchers.IO) { DashboardInfo.nextEvents(rt.context, AGENDA_EVENTS, weekAhead = true) }
        return JSONObject().put("events", JSONArray(events.map(::json)))
    }

    private fun json(e: NextEvent) = JSONObject().put("title", e.title).put("start", startOf(e, TimeZone.getDefault())).put("all_day", e.allDay)
        .apply { if (e.location.isNotBlank()) put("location", e.location) }

    fun notifications(rt: CarRuntime, app: String): JSONObject = withNotices(rt) { all ->
        JSONObject().put("notifications", JSONArray(CarTools.inApp(all, app) { CarTools.label(it.packageName) }.take(8).map {
            JSONObject().put("app", CarTools.label(it.packageName)).put("notification", it.title).put("text", it.text)
                .put("buttons", JSONArray(it.buttons.map { b -> b.label }))
        }))
    }

    /** Anything but one match is refused: the user said yes to one button of one notification. */
    fun press(rt: CarRuntime, title: String, button: String, app: String): JSONObject = withNotices(rt) { all ->
        val found = CarTools.inApp(CarTools.matches(all, title) { it.title }, app) { CarTools.label(it.packageName) }
        val n = found.singleOrNull() ?: return@withNotices CarTools.error(
            if (found.isEmpty()) "no notification called \"$title\" any more"
            else "several notifications match \"$title\", ask which one: " + found.joinToString { "${it.title} (${CarTools.label(it.packageName)}): ${it.text}" })
        val b = n.buttons.singleOrNull { it.label.equals(button.trim(), ignoreCase = true) }
            ?: return@withNotices CarTools.error("${n.title} has no button \"$button\"; buttons: " + n.buttons.joinToString { it.label }.ifEmpty { "none" })
        DiagLog.add("assistant: a button of a notification from ${n.packageName}")
        if (b.press()) CarTools.ok("pressed ${b.label}").put("notification", n.title).put("app", CarTools.label(n.packageName))
        else CarTools.error("the app no longer takes that button")
    }

    private fun withNotices(rt: CarRuntime, use: (List<AppNotice>) -> JSONObject): JSONObject {
        if (Settings(rt.context).messages.noticeApps.isEmpty())
            return CarTools.error("no app is picked for the car yet: in AARE on the phone, Messages, Notifications from other apps")
        val listener = CarNotificationListener.instance ?: return CarTools.noListener(rt.context, "notifications")
        return use(listener.notices())
    }
}

/** When [e] starts, as the phone's clock has it: "2027-01-04T09:30", or the day alone for one that lasts all day. */
internal fun startOf(e: NextEvent, zone: TimeZone): String =
    SimpleDateFormat(if (e.allDay) "yyyy-MM-dd" else "yyyy-MM-dd'T'HH:mm", Locale.ROOT)
        // The calendar keeps all-day events at midnight UTC, wherever the phone is.
        .apply { timeZone = if (e.allDay) TimeZone.getTimeZone("UTC") else zone }
        .format(Date(e.startMs))
