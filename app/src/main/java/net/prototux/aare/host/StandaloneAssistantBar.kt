package net.prototux.aare.host

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.launch.AppField
import net.prototux.aare.launch.AppLauncher
import net.prototux.aare.launch.LaunchEffect
import net.prototux.aare.launch.LaunchEvent
import net.prototux.aare.launch.LaunchModel
import net.prototux.aare.launch.LaunchSession
import net.prototux.aare.launch.Typing
import net.prototux.aare.media.Placeholder
import net.prototux.aare.ui.car.FieldKeyboard
import net.prototux.aare.ui.car.LaunchedAppSurface
import net.prototux.aare.ui.car.aboveKeyboard
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.car.rotaryArea
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.LocalCarDimens

/**
 * A phone assistant without a car app, opened on the car screen through [AppLauncher] instead of
 * the phone (an opt-in setting). Positioned like [AssistantBar], but hosts the app's own voice UI
 * (ACTION_VOICE_COMMAND / ACTION_ASSIST) on a virtual display rather than a car app template. It is
 * an ordinary phone app, so parked only like [net.prototux.aare.ui.car.StandaloneAppScreen]'s:
 * the runtime closes it when driving starts (not in passenger mode) and opens the assistant on the
 * phone instead while driving.
 */
@Composable
internal fun StandaloneAssistantBar(packageName: String, runtime: CarRuntime, modifier: Modifier, onClose: () -> Unit) {
    val context = LocalContext.current
    // A helper of its own: sharing the launched app's would close that app's display when this opens.
    // The model only runs the surface's steps here: its own "started" is not read. The bar's is
    // the one that counts, as a failed start releases the helper and gives up.
    val model = remember(packageName) { LaunchModel() }
    val field = remember(packageName) { AppField() }
    val session = remember(packageName) {
        // Died while open: as when it couldn't start, the assistant opens on the phone instead
        // (the bar then closes, and its release lets the dead helper go).
        LaunchSession.open(context, AppLauncher.KEY_ASSISTANT, packageName, model::send,
            onHelperDied = { runtime.assistantStandaloneFailed(packageName) },
            helper = { onDeath -> AppLauncher(context, AppLauncher.KEY_ASSISTANT, field, onDeath) })
    }
    var started by remember(packageName) { mutableStateOf(false) }

    // No Back handler of its own: the car's Back closes the bar (CarRuntime.back), and one installed
    // here would replace the handler of the screen underneath.
    DisposableEffect(packageName) {
        onDispose { if (LaunchEffect.Release in model.send(LaunchEvent.Disposed)) session.release() }
    }

    val d = LocalCarDimens.current
    Box(modifier.assistantBarPlace().rotaryArea(floating = true)) {
        Box(
            Modifier.widthIn(max = 960.dp).fillMaxWidth().height(420.dp)
                .clip(MaterialTheme.shapes.large).background(Color.Black),
        ) {
            var keyboardHeight by remember { mutableIntStateOf(0) }
            val restricted = runtime.ui.drivingRestricted
            // The bar can still be open as a drive begins.
            LaunchedEffect(restricted) { session.keyboardInCar(!restricted) }
            val keys = field.keys.takeUnless { restricted }
            LaunchedAppSurface(model, session, packageName, runtime.densityDpi, Modifier.aboveKeyboard(field, if (keys != null) keyboardHeight else 0).fillMaxSize(),
                start = { helper, surface, w, h -> helper.keyboardInCar(!runtime.ui.drivingRestricted); helper.startAssistant(surface, w, h, runtime.densityDpi, packageName) },
                onStarted = { ok ->
                    if (ok) started = true
                    else { session.release(); runtime.assistantStandaloneFailed(packageName) }
                }, place = "assistant bar")
            if (keys != null) FieldKeyboard(session, keys, closesOnEnter = false, onHide = { session.type(Typing.Stop) },
                Modifier.align(Alignment.BottomCenter).onSizeChanged { keyboardHeight = it.height })
            if (!started) Placeholder(stringResource(R.string.standalone_starting), loading = true)
            Box(
                Modifier.align(Alignment.TopEnd).size(d.touchTarget).clip(CircleShape).carClickable(CircleShape, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                ButtonIcon(Icons.Rounded.Close, stringResource(R.string.common_close), tint = Color.White)
            }
        }
    }
}
