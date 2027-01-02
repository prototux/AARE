package net.prototux.aare.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.SettingsBackup
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.theme.ReadTheme
import net.prototux.aare.ui.theme.ThemeException
import net.prototux.aare.ui.theme.ThemeFile
import net.prototux.aare.ui.theme.ThemeNotice
import net.prototux.aare.ui.theme.ThemeStore

/** What came of the last file: [refused] says why it can't be used; else [ignored] are the names in it that AARE doesn't know. */
internal class OpenedFile(val name: String, val refused: String? = null, val ignored: String? = null) {
    companion object {
        val Saver = listSaver<OpenedFile?, String?>({ f -> if (f == null) emptyList() else listOf(f.name, f.refused, f.ignored) }) { f ->
            if (f.isEmpty()) null else OpenedFile(f[0].orEmpty(), f[1], f[2])
        }
    }
}

/** "Open a theme file…", with the system's file picker. A theme that can be used is used at once, with Undo. */
@Composable
internal fun OpenThemeRow(onOpened: (OpenedFile) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val undo = LocalUndoOffer.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val name = withContext(Dispatchers.IO) { nameOf(context, uri) }
            val read = try {
                withContext(Dispatchers.IO) { readTheme(context, uri) }
            } catch (e: ThemeException) {
                return@launch onOpened(OpenedFile(name, refused = e.message.orEmpty()))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                DiagLog.add("theme file not read: ${e.javaClass.simpleName}")
                return@launch onOpened(OpenedFile(name, refused = context.getString(R.string.theme_cant_read)))
            }
            // Also refused when there are too many, or a picture can't be decoded after all.
            val added = tryOrSay(context) { ThemeStore.open(context, read) } ?: return@launch
            onOpened(OpenedFile(name, ignored = read.ignored.takeIf { it.isNotEmpty() }?.joinToString(limit = 10)))
            offerUndo(context, scope, undo, R.string.theme_opened, added)
        }
    }
    // Any type: no phone knows what a theme file is.
    val title = stringResource(R.string.theme_open_file)
    Box(Modifier.spotlight(title)) { Rows { SettingsRow(Icons.Rounded.Add, title, stringResource(R.string.theme_open_file_line)) { pick.launch(arrayOf("*/*")) } } }
}

private fun readTheme(context: Context, uri: Uri): ReadTheme {
    val bytes = context.contentResolver.openInputStream(uri)!!.use {
        try {
            SettingsBackup.readLimited(it, ThemeFile.MAX_BYTES)
        } catch (_: IllegalArgumentException) {
            throw ThemeException("the file is larger than ${ThemeFile.MAX_BYTES / 1024 / 1024} MB")
        }
    }
    return ReadTheme.parse(bytes.toString(Charsets.UTF_8)).checked()
}

private fun nameOf(context: Context, uri: Uri): String = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull() ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')

/** In place of the theme page: why [file] can't be used. The reason is the reader's, in English, as its author needs it. */
@Composable
internal fun RefusedFile(file: OpenedFile, themeInUse: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val reason = file.refused.orEmpty()
    BackHandler(onBack = onClose)
    Section(stringResource(R.string.theme_refused)) {
        Text(file.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text(reason, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.theme_refused_nothing_changed, themeInUse), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(file.name, "${file.name}: $reason"))
            }, modifier = Modifier.weight(1f, fill = false)) { Text(stringResource(R.string.theme_refused_copy)) }
            TextButton(onClick = onClose) { Text(stringResource(R.string.common_close)) }
        }
    }
}

/** What AARE did with the user's theme by itself ([LookPrefs.themeNotice]), until it is closed. */
@Composable
internal fun ThemeNoticeCard(settings: Settings) {
    var notice by remember { mutableStateOf(ThemeNotice.of(settings.look.themeNotice)) }
    val said = notice ?: return
    Section(null) {
        Text(text(said), style = MaterialTheme.typography.bodyMedium)
        if (said is ThemeNotice.Unreadable) SettingText(said.reason)
        TextButton(onClick = { settings.look.themeNotice = null; notice = null }) { Text(stringResource(R.string.common_ok)) }
    }
}

@Composable
private fun text(notice: ThemeNotice): String = when (notice) {
    is ThemeNotice.Kept -> stringResource(R.string.theme_notice_kept, notice.name)
    is ThemeNotice.Stopped -> if (notice.name.isEmpty()) stringResource(R.string.theme_notice_stopped_unnamed) else stringResource(R.string.theme_notice_stopped, notice.name)
    is ThemeNotice.Unreadable -> if (notice.name.isEmpty()) stringResource(R.string.theme_notice_unreadable_unnamed) else stringResource(R.string.theme_notice_unreadable, notice.name)
}

/** One line on the home screen, only when a theme was taken back: the theme page says more. */
@Composable
internal fun ThemeTakenBack(settings: Settings, refresh: Int, openThemes: () -> Unit) {
    val notice = remember(refresh) { ThemeNotice.of(settings.look.themeNotice) }
    if (notice == null || notice is ThemeNotice.Kept) return
    Rows { SettingsRow(Page.THEME.icon, stringResource(R.string.theme_taken_back), null, openThemes) }
}
