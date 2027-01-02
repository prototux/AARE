package net.prototux.aare.ui.layout

import android.widget.Toast
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.ui.car.CardImages

/** Opens the photo picker for the layout's or a card's picture and puts the imported one there. */
@Composable
internal fun rememberPicturePicker(edit: PhoneLayoutEdit): (ImagePickTarget) -> Unit {
    val ui = edit.ui
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(edit)
    // Photo picker (no storage permission needed); guard registry owner so JVM preview/mockup hosts stay safe.
    val launcher = if (LocalActivityResultRegistryOwner.current != null) {
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            val target = ui.pendingImageTarget
            ui.pendingImageTarget = null
            if (uri == null || target == null) return@rememberLauncherForActivityResult
            val appCtx = ctx.applicationContext
            val failedMsg = ctx.getString(R.string.dash_layout_picture_import_failed)
            ui.importingImage = true
            scope.launch {
                val id = try {
                    withContext(Dispatchers.IO) { CardImages.import(appCtx, uri) }
                } finally {
                    ui.importingImage = false
                }
                if (id != null) latest.applyPicture(target, id)
                else Toast.makeText(appCtx, failedMsg, Toast.LENGTH_SHORT).show()
            }
        }
    } else null
    return pick@{ target ->
        if (ui.importingImage || launcher == null) return@pick
        ui.pendingImageTarget = target
        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
}
