package net.prototux.aare.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.ui.theme.OwnTheme
import net.prototux.aare.ui.theme.ThemeFile
import net.prototux.aare.ui.theme.ThemeStore
import net.prototux.aare.ui.theme.freeName

/** What can be done with one of the user's own themes. */
internal enum class ThemeAction(val title: Int, val icon: ImageVector) {
    RENAME(R.string.theme_rename, Icons.Rounded.Edit),
    SHARE(R.string.theme_share, Icons.Rounded.Share),
    /** Only with something to take back. */
    RESET(R.string.theme_undo_changes, Icons.Rounded.Restore),
    DELETE(R.string.home_delete, Icons.Rounded.Delete);

    companion object {
        fun of(theme: OwnTheme) = entries.filter { it != RESET || theme.file != theme.start }
    }
}

/** Under an own theme's page: what can be done with it. */
@Composable
internal fun OwnThemeRows(theme: OwnTheme) {
    val act = rememberThemeActions()
    Rows { for (action in ThemeAction.of(theme)) SettingsRow(action.icon, stringResource(action.title), null) { act(action, theme) } }
}

/** The three dots on an own theme's picture. */
@Composable
internal fun ThemeMenu(theme: OwnTheme, act: (ThemeAction, OwnTheme) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.theme_menu, theme.file.name)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (action in ThemeAction.of(theme)) DropdownMenuItem(
                text = { Text(stringResource(action.title)) },
                leadingIcon = { Icon(action.icon, null) },
                onClick = { open = false; act(action, theme) },
            )
        }
    }
}

/** Does a [ThemeAction], with the dialog, the file picker or the Undo it takes. */
@Composable
internal fun rememberThemeActions(): (ThemeAction, OwnTheme) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val undo = LocalUndoOffer.current
    var renamed by rememberSaveable { mutableStateOf<String?>(null) }
    // By its id: Android may restart AARE while the picker is open.
    var shared by rememberSaveable { mutableStateOf<String?>(null) }
    // Not as JSON: some pickers would add .json to the name.
    val share = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val id = shared ?: return@rememberLauncherForActivityResult
        shared = null
        if (uri != null) scope.launch {
            tryOrSay(context) {
                withContext(Dispatchers.IO) {
                    val text = ThemeStore.toFile(context, id) ?: throw IOException("the theme is gone")
                    (context.contentResolver.openOutputStream(uri) ?: throw IOException("no stream")).use { it.write(text.toByteArray()) }
                }
            }
        }
    }
    renamed?.let { ThemeStore.find(it) }?.let { theme ->
        RenameDialog(theme.file.name, onClose = { renamed = null }) { name ->
            renamed = null
            scope.launch { rename(context, theme, name) }
        }
    }
    return { action, theme ->
        when (action) {
            ThemeAction.RENAME -> renamed = theme.id
            ThemeAction.SHARE -> { shared = theme.id; share.launch(fileName(theme.file.name)) }
            ThemeAction.RESET -> scope.launch { reset(context, scope, undo, theme) }
            ThemeAction.DELETE -> scope.launch { delete(context, scope, undo, theme) }
        }
    }
}

private suspend fun rename(context: Context, theme: OwnTheme, name: String) {
    val others = ThemeStore.own.value.filter { it.id != theme.id }.map { it.file.name }
    // As it is by now: it may have changed behind the dialog.
    val now = ThemeStore.find(theme.id) ?: return
    ThemeStore.change(context, theme.id, now.file.copy(name = freeName(name, others)))
}

private suspend fun reset(context: Context, scope: CoroutineScope, undo: UndoOffer?, theme: OwnTheme) {
    val before = theme.file
    ThemeStore.change(context, theme.id, theme.start)
    undo?.show(context.getString(R.string.theme_was_reset, before.name)) { scope.launch { ThemeStore.change(context, theme.id, before) } }
}

private suspend fun delete(context: Context, scope: CoroutineScope, undo: UndoOffer?, theme: OwnTheme) {
    val deleted = ThemeStore.delete(context, theme.id) ?: return
    undo?.show(context.getString(R.string.undo_deleted, theme.file.name)) { scope.launch { tryOrSay(context) { ThemeStore.undelete(context, deleted) } } }
}

/** What a theme called [name] is saved as: nothing in it that a file's name can't have. */
internal fun fileName(name: String): String =
    name.map { if (it.isLetterOrDigit() || it in " -_") it else '_' }.joinToString("").trim().ifEmpty { "theme" } + ThemeFile.SUFFIX

@Composable
private fun RenameDialog(name: String, onClose: () -> Unit, onName: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(name) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.theme_rename)) },
        text = { OutlinedTextField(text, { text = it.take(ThemeFile.MAX_NAME) }, label = { Text(stringResource(R.string.theme_name)) }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onName(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.home_save)) } },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.common_cancel)) } },
    )
}
