package net.prototux.aare.car

import android.view.KeyEvent
import androidx.annotation.StringRes
import net.prototux.aare.R
import net.prototux.aare.link.CarKeyCodes

/**
 * What a remapped steering-wheel or dash button does (`SessionInput.onKey`), one of AARE's own
 * actions. Stored by [id] in `Settings.controls.carKeyMap`; a key with no entry there keeps its normal
 * behaviour, so an action here is never mandatory to pick.
 */
enum class CarKeyAction(val id: String, @StringRes val labelRes: Int) {
    HOME("home", R.string.setup_car_action_home),
    /** The dashboard, and from there the app list and back: Home without the layout picker. */
    HOME_APPS("home_apps", R.string.setup_car_action_home_apps),
    BACK("back", R.string.setup_car_action_back),
    ASSISTANT("assistant", R.string.setup_car_action_assistant),
    PLAY_PAUSE("play_pause", R.string.setup_car_action_play_pause),
    NEXT("next", R.string.setup_car_action_next),
    PREVIOUS("previous", R.string.setup_car_action_previous),
    OPEN_NAVIGATION("open_navigation", R.string.setup_car_action_open_navigation),
    OPEN_MEDIA("open_media", R.string.setup_car_action_open_media),
    OPEN_PHONE("open_phone", R.string.setup_car_action_open_phone),
    /** The dashboard's next saved layout (Automatic among them), see the dashboard's layout switch. */
    NEXT_LAYOUT("next_layout", R.string.setup_car_action_next_layout),
    /** The dashboard with its layout picker open; again, the picker closes. */
    LAYOUT_PICKER("layout_picker", R.string.setup_car_action_layout_picker),
    /** The car's own screen, as HOME held does by default. */
    EXIT_TO_CAR("exit_to_car", R.string.dash_menu_exit_to_car),
    NOTHING("nothing", R.string.setup_car_action_nothing),
    ;

    companion object {
        fun byId(id: String): CarKeyAction? = entries.firstOrNull { it.id == id }
    }
}

/** The action a remapped key (or, with the holds' map, a held one) dispatches to, or null to keep the key's normal behaviour. */
fun resolveCarKeyAction(map: Map<Int, String>, code: Int): CarKeyAction? = map[code]?.let(CarKeyAction::byId)

/**
 * The encoding behind `Settings.controls.carKeyMap`, `carKeyHoldMap` and `carKeysSeen` (a code to a string:
 * an action id, or a readable key name): one `SharedPreferences` string set entry per key, as
 * "code\tvalue". Pure, so it's tested without a `SharedPreferences` of its own.
 */
object CarKeyMapCodec {
    fun encode(map: Map<Int, String>): Set<String> = map.map { (code, value) -> "$code\t$value" }.toSet()

    fun decode(entries: Set<String>): Map<Int, String> = entries.mapNotNull { e ->
        val i = e.indexOf('\t')
        if (i <= 0) null else e.substring(0, i).toIntOrNull()?.let { it to e.substring(i + 1) }
    }.toMap()
}

/**
 * A readable name for the car's key [code] on the "Car buttons" page: the string for a key it
 * names, with BUTTON_1 to BUTTON_16 as "Button 1" to "Button 16" (the format is
 * `setup_car_key_button`), or null for any other, shown by its stored name.
 */
@StringRes
fun carKeyLabelRes(code: Int): Int? = when (code) {
    KeyEvent.KEYCODE_DPAD_UP -> R.string.setup_car_key_up
    KeyEvent.KEYCODE_DPAD_DOWN -> R.string.setup_car_key_down
    KeyEvent.KEYCODE_DPAD_LEFT -> R.string.setup_car_key_left
    KeyEvent.KEYCODE_DPAD_RIGHT -> R.string.setup_car_key_right
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> R.string.setup_car_key_select
    KeyEvent.KEYCODE_BACK -> R.string.setup_car_key_back
    KeyEvent.KEYCODE_HOME -> R.string.setup_car_key_home
    KeyEvent.KEYCODE_MENU -> R.string.setup_car_key_menu
    KeyEvent.KEYCODE_SEARCH -> R.string.setup_car_key_search
    KeyEvent.KEYCODE_CALL -> R.string.setup_car_key_call
    KeyEvent.KEYCODE_ENDCALL -> R.string.setup_car_key_end_call
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> R.string.setup_car_key_play_pause
    KeyEvent.KEYCODE_MEDIA_NEXT -> R.string.setup_car_key_next
    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> R.string.setup_car_key_previous
    KeyEvent.KEYCODE_VOLUME_UP -> R.string.setup_car_key_volume_up
    KeyEvent.KEYCODE_VOLUME_DOWN -> R.string.setup_car_key_volume_down
    KeyEvent.KEYCODE_VOLUME_MUTE -> R.string.setup_car_key_mute
    KeyEvent.KEYCODE_MUSIC, CarKeyCodes.KEYCODE_MEDIA -> R.string.setup_car_key_media
    CarKeyCodes.KEYCODE_NAVIGATION -> R.string.setup_car_key_navigation
    CarKeyCodes.KEYCODE_RADIO -> R.string.setup_car_key_radio
    CarKeyCodes.KEYCODE_TEL -> R.string.setup_car_key_tel
    in KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16 -> R.string.setup_car_key_button
    else -> null
}
