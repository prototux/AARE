package net.prototux.aare.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.car.CarProtocol
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.transport.carplay.CarPlayStore

/** What AARE is to the car, for every car. A car can have its own choice on its page ([CarConnectionCard]). */
@Composable
internal fun ConnectAsSettings(settings: Settings, refresh: Int) {
    val ctx = LocalContext.current
    val known = remember { KnownHeadUnits(ctx) }
    var all by remember { mutableStateOf(settings.link.protocol) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Section(stringResource(R.string.connect_as_every_car)) {
            for (p in CarProtocol.entries) Option(stringResource(p.title), stringResource(p.hint), p == all) {
                all = p; settings.link.protocol = p
                // A car that is connected right now may be one that the new choice makes a car.
                if (settings.link.wireless) ProjectionService.probeWireless(ctx)
            }
            Spacer(Modifier.height(8.dp))
            Hint(R.string.connect_as_next)
            Hint(R.string.connect_as_own_choice)
        }
        // Any car's own choice too.
        if (all == CarProtocol.CARPLAY || known.anySpeaks(CarProtocol.CARPLAY)) CarPlaySection(settings, refresh)
    }
}

/** What CarPlay needs that AARE may not have. */
@Composable
private fun CarPlaySection(settings: Settings, refresh: Int) {
    val ctx = LocalContext.current
    var typed by remember { mutableStateOf(settings.link.phoneBluetoothAddress) }
    // Null while it's being looked for.
    var found by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(typed, refresh) {
        delay(400) // not for each letter typed: looking may start a helper
        found = withContext(Dispatchers.IO) { CarPlayStore(ctx).phoneAddress(ctx, settings) } != null
    }
    Section(stringResource(R.string.connect_as_carplay)) {
        if (!settings.link.wireless) { Hint(R.string.connect_as_wireless_off); Spacer(Modifier.height(8.dp)) }
        if (found == true) Hint(R.string.connect_as_address_found)
        if (found == false || typed.isNotEmpty()) OutlinedTextField(typed, { typed = it; settings.link.phoneBluetoothAddress = it.trim() }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.connect_as_address)) },
            supportingText = { Text(stringResource(R.string.connect_as_address_hint)) },
            singleLine = true)
    }
}

@Composable
private fun Option(title: String, hint: String, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onSelect).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Hint(text: Int) = Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

internal val CarProtocol.title get() = when (this) {
    CarProtocol.AAP -> R.string.connect_as_aap
    CarProtocol.CARPLAY -> R.string.connect_as_carplay_experimental
}

private val CarProtocol.hint get() = when (this) {
    CarProtocol.AAP -> R.string.connect_as_aap_hint
    CarProtocol.CARPLAY -> R.string.connect_as_carplay_hint
}
