package net.prototux.aare.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.privileged.PrivilegedState

/**
 * What Shizuku and root allow now ([Privileged]), kept current while the caller is on screen:
 * granting or revoking Shizuku, or starting or stopping it, shows at once, as allowing root does.
 */
@Composable
internal fun rememberPrivileged(context: Context = LocalContext.current): PrivilegedState {
    // Read once on the first composition, so the first frame is already right.
    remember { Privileged.refresh(context) }
    DisposableEffect(Unit) {
        val watch = Privileged.watch(context)
        onDispose { watch.close() }
    }
    val state by Privileged.state.collectAsState()
    return state
}
