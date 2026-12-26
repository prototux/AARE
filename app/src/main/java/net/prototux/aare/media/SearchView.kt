package net.prototux.aare.media

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.host.templates.CarKeyboard
import net.prototux.aare.host.templates.KeyboardMode
import net.prototux.aare.host.templates.KeyboardSink

/**
 * Search entry. The car screen is a virtual display where the phone's IME does not appear, so
 * we draw our own keyboard; like Android Auto, it is locked while driving.
 */
@Composable
internal fun SearchView(ui: MediaUi, driving: Boolean) {
    if (driving) {
        Placeholder(stringResource(R.string.search_parked_only), loading = false, icon = Icons.Rounded.Search)
        return
    }
    val sink = remember(ui) {
        object : KeyboardSink {
            override fun type(text: String) { ui.query += text }
            override fun backspace() { ui.query = ui.query.dropLast(1) }
            override fun submit() = ui.search(ui.query)
            override fun hide() { ui.back() }
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        CarKeyboard(KeyboardMode.Text, sink, Icons.Rounded.Search, keyHeight = 76.dp, share = 1f, submitEnabled = ui.query.isNotBlank())
    }
}
