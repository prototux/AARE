package net.prototux.aare.host.projected

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.Rect
import android.os.Parcel
import android.view.Surface

/** The car, as a projected app is told of it. */
internal data class ProjectedCarInfo(val make: String, val model: String, val year: String)

/** The screen a projected app draws: [covered] of it, from its edges, lies under something else, and the app keeps its controls out of there. */
internal data class ProjectedScreen(val width: Int, val height: Int, val dpi: Int, val covered: Rect = Rect(), val night: Boolean = false)

/**
 * The private `com.google.android.gms.car` protocol that Google Maps' Android Auto screen speaks, as far as
 * AARE needs it: the numbers of its calls and the objects in them. It isn't documented; this is what Maps
 * 26.50 reads and answers, tried out call by call (docs/maps-projection.md).
 */
internal object ProjectedProtocol {
    const val PROJECTION = "com.google.android.gms.car.ICarProjection"
    const val CALLBACK = "com.google.android.gms.car.ICarProjectionCallback"
    const val CAR = "com.google.android.gms.car.ICar"
    const val DISPLAYS = "com.google.android.gms.car.display.manager.ICarDisplayManager"
    const val DISPLAY = "com.google.android.gms.car.display.manager.ICarDisplay"
    const val CONNECTION_LISTENER = "com.google.android.gms.car.ICarConnectionListener"
    const val INPUT = "com.google.android.gms.car.input.IProxyInputConnection"

    /** What the host asks of the app (`ICarProjection`). */
    object App {
        const val SETUP = 1
        const val INTENT = 3
        const val RESUME = 4
        const val PAUSE = 5
        /** The app builds its screen anew for what it doesn't handle, half a second long: a new size, not the night. */
        const val CONFIGURATION = 6
        const val TOUCH = 7
        const val KEY = 8
        const val STOP = 9
        /** The keyboard the app asked for is gone. */
        const val INPUT_STOPPED = 12
        /** Another surface of the same size, taken at once. With another size Maps crashes: [CONFIGURATION] is for that. */
        const val SURFACE = 17
        const val FOCUS = 20
        /** What of the screen is covered, taken at once. */
        const val COVERED = 22
        const val START = 26
    }

    /** What the app tells the host (`ICarProjectionCallback`). */
    object Callback {
        const val STARTED = 1
        const val ENDED = 3
        const val KEYBOARD = 16
        const val NO_KEYBOARD = 17
        const val OPEN = 21
        const val PRIORITY = 24
        const val PRIORITY_2 = 25
    }

    /** What the app asks of the car (`ICar`). */
    object Car {
        const val INFO = 1
        const val UI_INFO = 2
        const val CONNECTED = 3
        const val CONNECTION_TYPE = 4
        const val ADD_LISTENER = 5
        const val REMOVE_LISTENER = 6
        const val OPEN = 10
        const val OPEN_2 = 75
        /** A setting by its name and with its default, which is the answer unless AARE has another. */
        val FLAG_SETTINGS = setOf(19, 71)
        const val INT_SETTING = 68
        val TEXT_SETTINGS = setOf(23, 72)
        const val LIST_SETTING = 55
        const val DISPLAYS = 77
        /** Parts of the car AARE gives nothing of: sensors, sound, guidance, calls, media, messages. */
        val PARTS = setOf(7, 8, 9, 12, 14, 17, 57)
    }

    /** `ICarDisplayManager` and `ICarDisplay`. */
    object Display {
        const val GET = 3
        const val UI_INFO = 3
        const val DISPLAY = 6
        const val COVERED = 9
        const val FEATURES = 12
        const val LIST = 15
    }

    /** `IProxyInputConnection`: the field the app asked a keyboard for. */
    object Input {
        const val DELETE_AROUND = 5
        const val COMMIT_TEXT = 9
        const val EDITOR_ACTION = 11
    }

    /** The one setting AARE has an answer of its own to, and that: the design Android Auto has had since 2023. */
    const val FEATURES_SETTING = "car_module_feature_set"
    val FEATURES = listOf("COOLWALK")

    /** What changed, for [App.CONFIGURATION]. */
    const val NIGHT_CHANGED = ActivityInfo.CONFIG_UI_MODE
    const val SIZE_CHANGED = ActivityInfo.CONFIG_SCREEN_SIZE or ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_DENSITY

    private const val MAIN_DISPLAY = 0

    /** `DrawingSpec`: where the app draws, and how large. */
    fun drawingSpec(p: Parcel, screen: ProjectedScreen, surface: Surface) = SafeParcel.write(p) {
        intField(p, 1, screen.width)
        intField(p, 2, screen.height)
        intField(p, 3, screen.dpi)
        parcelableField(p, 4, surface)
        parcelableField(p, 5, screen.covered)
        intField(p, 6, 0)
        intField(p, 7, MAIN_DISPLAY)
    }

    /** `CarInfo`. No id, which an app could tell this very car by. */
    fun carInfo(p: Parcel, car: ProjectedCarInfo) = SafeParcel.write(p) {
        stringField(p, 1, car.make)
        stringField(p, 2, car.model)
        stringField(p, 3, car.year)
        stringField(p, 4, "AARE")
        // The version of Android Auto's protocol.
        intField(p, 5, 1)
        intField(p, 6, 7)
        intField(p, 7, 0)
        intField(p, 8, 0)
        for (id in 9..12) stringField(p, id, "")
        for (id in 13..15) intField(p, id, 0)
        stringField(p, 16, "")
        stringField(p, 17, "")
        intField(p, 18, 1)
    }

    /** `CarUiInfo`: a touchscreen and nothing else. Without one Maps shows a map with no controls. */
    fun carUiInfo(p: Parcel) = SafeParcel.write(p) {
        for (id in listOf(1, 3, 4, 6, 8, 9, 10)) intField(p, id, 0)
        booleanField(p, 2, true)
        intField(p, 7, CAPACITIVE)
    }

    private const val CAPACITIVE = 2

    /** `CarDisplay`, the main one. */
    fun carDisplay(p: Parcel, screen: ProjectedScreen) = SafeParcel.write(p) {
        objectField(p, 1) { SafeParcel.write(p) { intField(p, 1, MAIN_DISPLAY) } }
        intField(p, 2, 0)
        intField(p, 3, screen.dpi)
        parcelableField(p, 4, Point(screen.width, screen.height))
        parcelableField(p, 5, screen.covered)
        intField(p, 6, 0)
        stringField(p, 7, "main")
        parcelableField(p, 8, screen.covered)
    }

    /** `CarDisplayUiFeatures`: nothing is resized from the car's side. */
    fun displayFeatures(p: Parcel) = SafeParcel.write(p) {
        intField(p, 1, 0)
        intField(p, 2, 7)
    }

    /** `InputFocusChangedEvent`: the app has the finger's attention, or no longer. */
    fun focus(p: Parcel, focused: Boolean) = SafeParcel.write(p) {
        booleanField(p, 1, focused)
        booleanField(p, 2, true)
        intField(p, 3, -1)
    }

    /** [phone]'s configuration, as it is on [screen]. */
    fun configuration(phone: Configuration, screen: ProjectedScreen) = Configuration(phone).apply {
        uiMode = Configuration.UI_MODE_TYPE_CAR or if (screen.night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        densityDpi = screen.dpi
        screenWidthDp = screen.width * 160 / screen.dpi
        screenHeightDp = screen.height * 160 / screen.dpi
        smallestScreenWidthDp = minOf(screenWidthDp, screenHeightDp)
        orientation = if (screen.width > screen.height) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        touchscreen = Configuration.TOUCHSCREEN_FINGER
    }
}
