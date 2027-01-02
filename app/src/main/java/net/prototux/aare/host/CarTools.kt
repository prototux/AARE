package net.prototux.aare.host

import net.prototux.aare.Settings
import net.prototux.aare.notify.CarNotificationListener
import net.prototux.aare.notify.Conversation
import net.prototux.aare.permissions.Capability
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.car.CarAppKind
import net.prototux.aare.ui.car.CarScreen
import net.prototux.aare.ui.car.PhoneStatusInfo
import org.json.JSONArray
import org.json.JSONObject

/**
 * What a voice assistant may do with the car: the tools its LLM can call while it runs on AARE
 * (see CarControlProvider). Specs use the function-calling JSON schema: name, description,
 * parameters, plus "confirm" and "silent" flags in the style of Lapin's device tools. For those who
 * write an assistant: docs/assistant-tools.md.
 */
object CarTools {

    fun specs(): JSONArray = JSONArray().apply {
        put(tool("car_status", "What the car screen shows now: driving or parked, day or night, the app on screen, navigation " +
            "(next turn, distance, arrival), what is playing, the phone's battery and signal, and what the car's sensors report " +
            "(\"vehicle\": speed, fuel or battery and range, odometer, outside temperature, open doors, lights, tyre pressures, warnings; " +
            "only what this car provides). Use it before answering questions about the trip or the car."))
        put(tool("car_navigate", "Start navigation to a place in the car's navigation app, shown on the car screen.",
            param("destination", "string", "address, place name or category as the user said it") to true))
        put(tool("car_stop_navigation", "End the navigation that is running in the car.", silent = true))
        put(tool("car_play", "Search for music or a podcast (a song, an artist, an album, a show) and play it in the car. " +
            "To resume what was playing, use car_media.",
            param("query", "string", "what to play, as the user said it, without the app's name") to true,
            param("app", "string", "the music app, only if the user named one") to false))
        put(tool("car_call", "Call a contact or a phone number. The car screen then asks the user, who has to tap Call there: " +
            "say so, and don't ask them yourself first.",
            param("name", "string", "the contact's name, as the user said it; AARE looks the number up") to false,
            param("number", "string", "the phone number, only if the user said one or you looked up a business") to false,
            param("type", "string", "which of the contact's numbers (mobile, home, work…), only if the user said so or AARE asked") to false))
        put(tool("car_media", "Control the music or podcast playing in the car.",
            param("action", "string", "play, pause, next or previous", listOf("play", "pause", "next", "previous")) to true, silent = true))
        put(tool("car_open", "Show something on the car screen: an app by its name (\"CoMaps\", \"Spotify\", \"WhatsApp\"…), " +
            "\"home\" (map and media), \"apps\" (all apps) or \"phone screen\" (the phone's own screen).",
            param("what", "string", "app name, home, apps or phone screen") to true, silent = true))
        put(tool("car_messages", "Read the latest messages received on the phone (WhatsApp, Signal, SMS…), newest first, to read them out to the driver.",
            param("app", "string", "only this messaging app, if the user named one") to false))
        put(tool("car_reply", "Reply to a conversation from car_messages (WhatsApp, Signal, SMS…), with the user's words. " +
            "Read the message back first: the user confirms before it is sent.",
            param("conversation", "string", "the conversation's name, as car_messages gives it (a contact or a group)") to true,
            param("message", "string", "the reply, as the user wants it sent") to true,
            param("app", "string", "the conversation's app, as car_messages gives it, when several conversations have that name") to false,
            confirm = true, summary = "reply “{message}” to {conversation}"))
        put(tool("car_mark_read", "Mark a conversation from car_messages as read.",
            param("conversation", "string", "the conversation's name, as car_messages gives it") to true,
            param("app", "string", "the conversation's app, as car_messages gives it, when several conversations have that name") to false,
            silent = true))
        put(tool("car_agenda", "The user's next appointments (at most five, within a week) with their places. " +
            "An appointment's place can be given to car_navigate."))
        put(tool("car_notifications", "Read the notifications of the other apps the user picked for the car (smart home, parking, deliveries…), " +
            "with their buttons. Messages are in car_messages instead.",
            param("app", "string", "only this app, if the user named one") to false))
        put(tool("car_notification_button", "Press a button of a notification from car_notifications, such as \"Open\" for the garage door.",
            param("notification", "string", "the notification's title, as car_notifications gives it") to true,
            param("button", "string", "the button, as car_notifications gives it") to true,
            param("app", "string", "the notification's app, when several notifications have that title") to false,
            confirm = true, summary = "press “{button}” on “{notification}”"))
        put(tool("car_display", "Switch the car screen to dark or light colors, or back to the car's own day/night setting.",
            param("mode", "string", "dark, light or auto", listOf("dark", "light", "auto")) to true, silent = true))
    }

    /** Runs [name] on [runtime], waiting for a player or the contacts if it has to (main thread, which stays free meanwhile). */
    suspend fun run(runtime: CarRuntime, name: String, args: JSONObject): JSONObject = when (name) {
        "car_play" -> MoreCarTools.play(runtime, args.optString("query"), args.optString("app"))
        "car_call" -> MoreCarTools.call(runtime, args.optString("name"), args.optString("number"), args.optString("type"))
        "car_agenda" -> MoreCarTools.agenda(runtime)
        else -> runNow(runtime, name, args)
    }

    /** The tools that have their answer at once (main thread). */
    fun runNow(runtime: CarRuntime, name: String, args: JSONObject): JSONObject = when (name) {
        "car_status" -> status(runtime)
        "car_navigate" -> navigate(runtime, args.optString("destination"))
        "car_media" -> media(runtime, args.optString("action"))
        "car_open" -> open(runtime, args.optString("what"))
        "car_messages" -> messages(runtime, args.optString("app"))
        "car_reply" -> reply(runtime, args.optString("conversation"), args.optString("app"), args.optString("message"))
        "car_mark_read" -> markRead(args.optString("conversation"), args.optString("app"))
        "car_display" -> display(runtime, args.optString("mode"))
        "car_stop_navigation" -> stopNavigation(runtime)
        "car_notifications" -> MoreCarTools.notifications(runtime, args.optString("app"))
        "car_notification_button" -> MoreCarTools.press(runtime, args.optString("notification"), args.optString("button"), args.optString("app"))
        else -> error("unknown car tool $name")
    }

    private fun status(rt: CarRuntime): JSONObject {
        val ui = rt.ui
        val o = JSONObject()
            .put("car", ui.headUnitName)
            .put("driving", ui.drivingRestricted)
            .put("night", ui.night)
            .put("on_screen", when (val s = ui.screen) {
                CarScreen.Dashboard -> "home"
                CarScreen.Launcher -> "app list"
                is CarScreen.App -> ui.app(s.appId)?.label ?: "an app"
            })
        ui.phoneGuidance?.let { g ->
            o.put("navigation", JSONObject().put("app", g.appLabel).put("next", listOf(g.primary, g.secondary).filter { it.isNotBlank() }.joinToString(", "))
                .put("trip", g.detail))
        } ?: ui.app(ui.activeNavAppId)?.let { o.put("navigation_app", it.label) }
        ui.nowPlaying?.let { np ->
            o.put("now_playing", JSONObject().put("title", np.title).put("artist", np.subtitle).put("playing", np.playing)
                .put("app", ui.app(np.appId)?.label ?: ""))
        }
        runCatching { PhoneStatusInfo.read(rt.context) }.getOrNull()?.let { p ->
            o.put("phone", JSONObject().put("battery_percent", p.battery).put("charging", p.charging).put("signal_bars", p.signal ?: 0))
        }
        VehicleStatus.json(net.prototux.aare.car.CarData.state.value)?.let { o.put("vehicle", it) }
        return o
    }

    private fun navigate(rt: CarRuntime, destination: String): JSONObject {
        if (destination.isBlank()) return error("no destination")
        // The Car App Library's navigation intent: a geo: query the app resolves itself.
        if (!rt.navigateTo(destination)) return error("no navigation app in the car; the phone's own navigation app can be used instead")
        val nav = rt.ui.app(rt.ui.activeNavAppId)?.label ?: "the navigation app"
        return ok("searching for \"$destination\" in $nav on the car screen; the driver picks the result if there are several")
    }

    private fun stopNavigation(rt: CarRuntime): JSONObject = when {
        rt.stopNavigation() -> ok("the navigation has ended")
        // Directions read from a phone app's notification: there is nothing to end it with.
        rt.ui.phoneGuidance != null -> error("${rt.ui.phoneGuidance?.appLabel} navigates on the phone, it can only be ended there")
        else -> error("no navigation is running")
    }

    private fun media(rt: CarRuntime, action: String): JSONObject {
        val playing = rt.media.playback.value?.playWanted == true
        when (action) {
            "play" -> if (!playing) rt.media.playPausePressed()
            "pause" -> if (playing) rt.media.playPause()
            "next" -> rt.media.next()
            "previous" -> rt.media.previous()
            else -> return error("unknown action $action")
        }
        return ok(action)
    }

    private fun open(rt: CarRuntime, what: String): JSONObject {
        val w = what.trim().lowercase()
        val ui = rt.ui
        when (w) {
            // Through the car's own actions, which also close a second pane: setting the screen
            // directly would leave a split's secondary app behind for the next app opened.
            "home", "dashboard", "map" -> { rt.actions.goHome(); return ok("home") }
            "apps", "app list", "launcher" -> { rt.actions.openLauncher(); return ok("app list") }
        }
        // "Exit to car" isn't an app: a loose match on "car" mustn't take the screen away.
        val apps = ui.apps.filter { it.kind != CarAppKind.EXIT }
        val app = apps.firstOrNull { it.label.equals(what.trim(), ignoreCase = true) }
            ?: apps.firstOrNull { it.label.lowercase().contains(w) || w.contains(it.label.lowercase()) }
            ?: return error("no app called \"$what\" in the car; apps: " + apps.joinToString { it.label })
        rt.actions.openApp(app)
        return ok("${app.label} is on the car screen")
    }

    private fun messages(rt: CarRuntime, app: String): JSONObject {
        val listener = CarNotificationListener.instance ?: return noListener(rt.context, "conversations").apply { if (has("conversations")) put("count", 0) }
        val list = listener.conversations()
        val filtered = inApp(list, app) { label(it.packageName) }
        val out = JSONArray()
        filtered.take(8).forEach { c ->
            out.put(JSONObject().put("app", label(c.packageName)).put("conversation", c.title).put("can_reply", c.canReply)
                .put("messages", JSONArray(c.messages.takeLast(5).map { m -> if (m.sender.isNotBlank()) "${m.sender}: ${m.text}" else m.text })))
        }
        return JSONObject().put("conversations", out).put("count", filtered.size)
    }

    /**
     * The items whose title matches [name]: the exact matches if there are any, else the titles that contain it.
     * Blank names and blank titles never match, and a title is never matched by being part of the name ("Al" in
     * "Alice"): a reply must not go to a conversation the driver didn't name.
     */
    internal fun <T> matches(items: List<T>, name: String, title: (T) -> String): List<T> {
        val n = name.trim()
        if (n.isEmpty()) return emptyList()
        val named = items.filter { title(it).isNotBlank() }
        return named.filter { title(it).trim().equals(n, ignoreCase = true) }.ifEmpty { named.filter { title(it).contains(n, ignoreCase = true) } }
    }

    /** The items of [app] (a part of the app's name, as the user said it), or all of them if it's blank. */
    internal fun <T> inApp(items: List<T>, app: String, appName: (T) -> String): List<T> =
        if (app.isBlank()) items else items.filter { appName(it).contains(app.trim(), ignoreCase = true) }

    /**
     * Runs [use] on the one conversation called [name] (in [app], if given), or gives back the error. The
     * assistant's confirmation shows the name the LLM sent, so anything but a single match is refused, and the
     * result names the conversation used. Two conversations with the same name (Mom on WhatsApp and SMS) are told
     * apart by their app.
     */
    private fun withConversation(name: String, app: String, where: String, use: (Conversation) -> JSONObject): JSONObject {
        if (name.isBlank()) return error("which conversation?")
        val found = inApp(matches(CarNotificationListener.instance?.conversations().orEmpty(), name) { it.title }, app) { label(it.packageName) }
        val inWhat = if (app.isBlank()) "" else " in $app"
        return when (found.size) {
            1 -> use(found[0])
            0 -> error("no conversation called \"$name\"$inWhat$where")
            else -> error("several conversations match \"$name\"$inWhat, ask which one, then call again with its name and app: " +
                found.joinToString { "${it.title} (${label(it.packageName)})" })
        }
    }

    private fun reply(rt: CarRuntime, name: String, app: String, message: String): JSONObject {
        val listener = CarNotificationListener.instance ?: return if (Capability.NOTIFICATION_LISTENER.granted(rt.context)) {
            CarNotificationListener.rebind(rt.context)
            error("the messages aren't available yet, try again in a moment")
        } else error("AARE has no notification access on the phone")
        if (message.isBlank()) return error("empty message")
        return withConversation(name, app, " among the unread messages") { c ->
            when {
                !c.canReply -> error("${c.title}'s app doesn't allow replies from notifications")
                listener.reply(c, message.trim()) -> resolved(ok("sent to ${c.title}"), c)
                else -> error("the app refused the reply")
            }
        }
    }

    private fun markRead(name: String, app: String): JSONObject = withConversation(name, app, "") { c ->
        val pi = c.markRead ?: return@withConversation error("${c.title}'s app has no mark-as-read action")
        if (runCatching { pi.send() }.isSuccess) resolved(ok("marked as read"), c) else error("the app refused")
    }

    /** Adds the conversation actually used to a result. */
    private fun resolved(result: JSONObject, c: Conversation) = result.put("conversation", c.title).put("app", label(c.packageName))

    /** An app's name for the assistant, or its package if unknown. */
    internal fun label(pkg: String): String {
        val pm = CarNotificationListener.instance?.packageManager ?: return pkg
        return runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
    }

    private fun display(rt: CarRuntime, mode: String): JSONObject {
        val theme = when (mode) {
            "dark" -> LookPrefs.THEME_DARK
            "light" -> LookPrefs.THEME_LIGHT
            "auto" -> LookPrefs.THEME_AUTO
            else -> return error("unknown mode $mode")
        }
        Settings(rt.context).look.carTheme = theme
        return ok(mode)
    }

    /** No listener bound: either no access at all, or Android hasn't (re)bound it yet. */
    internal fun noListener(context: android.content.Context, list: String): JSONObject =
        if (Capability.NOTIFICATION_LISTENER.granted(context)) {
            CarNotificationListener.rebind(context)
            JSONObject().put(list, JSONArray())
        } else error("AARE has no notification access on the phone")

    internal fun ok(what: String): JSONObject = JSONObject().put("ok", true).put("result", what)
    /** [what] went wrong, in words for the model; [reason] for the assistant itself, where it may react. */
    internal fun error(what: String, reason: String? = null): JSONObject =
        JSONObject().put("ok", false).put("error", what).apply { if (reason != null) put("reason", reason) }

    private class Param(val name: String, val json: JSONObject)

    private fun param(name: String, type: String, description: String, enum: List<String>? = null) =
        Param(name, JSONObject().put("type", type).put("description", description).apply { enum?.let { put("enum", JSONArray(it)) } })

    private fun tool(name: String, description: String, vararg params: Pair<Param, Boolean>, silent: Boolean = false,
                     confirm: Boolean = false, summary: String = ""): JSONObject {
        val props = JSONObject()
        params.forEach { (p, _) -> props.put(p.name, p.json) }
        return JSONObject()
            .put("name", name)
            .put("description", description)
            .put("parameters", JSONObject().put("type", "object").put("properties", props)
                .put("required", JSONArray(params.filter { it.second }.map { it.first.name })))
            .put("confirm", confirm)
            .put("silent", silent)
            .apply { if (summary.isNotEmpty()) put("summary", summary) }
    }
}
