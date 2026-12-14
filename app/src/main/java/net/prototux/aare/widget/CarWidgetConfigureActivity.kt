package net.prototux.aare.widget

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.theme.PhoneTheme

/**
 * Chooses the Bluetooth device a [CarWidgetProvider] connects to, and the name on its button.
 * Android runs it when the widget is placed, and again from the launcher's "reconfigure".
 */
class CarWidgetConfigureActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Unless the choice is saved below, the launcher removes the widget again.
        setResult(Activity.RESULT_CANCELED)
        appWidgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val devices = bondedDevices()
        val chosen = CarWidgetProvider.address(this, appWidgetId)
        val name = CarWidgetProvider.label(this, appWidgetId)
        setContent {
            PhoneTheme(dark = isSystemInDarkTheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Content(
                        devices = devices,
                        initialName = name,
                        chosen = chosen,
                        onSave = { label, address -> save(label, address) },
                        onCancel = { finish() },
                    )
                }
            }
        }
    }

    @Composable
    private fun Content(
        devices: List<Pair<String, String>>,
        initialName: String?,
        chosen: String?,
        onSave: (String, String) -> Unit,
        onCancel: () -> Unit,
    ) {
        var name by remember { mutableStateOf(initialName.orEmpty()) }
        var selected by remember { mutableStateOf(chosen) }
        // A name the driver already wrote must not be replaced when they pick another device.
        var typedName by remember { mutableStateOf(!initialName.isNullOrBlank()) }
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp)) {
            Text(stringResource(R.string.widget_config_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.widget_config_hint), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; typedName = true },
                label = { Text(stringResource(R.string.widget_config_name_label)) },
                placeholder = { Text(stringResource(R.string.widget_car_default_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            if (devices.isEmpty()) {
                Text(stringResource(R.string.widget_config_empty), style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(devices) { (label, address) ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    selected = address
                                    if (!typedName) name = label
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = address.equals(selected, ignoreCase = true), onClick = {
                                selected = address
                                if (!typedName) name = label
                            })
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                                Text(address, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { selected?.let { onSave(name.trim(), it) } },
                    enabled = selected != null && name.isNotBlank(),
                ) { Text(stringResource(R.string.home_save)) }
            }
        }
    }

    private fun save(label: String, address: String) {
        CarWidgetProvider.save(this, appWidgetId, label, address)
        CarWidgetProvider.update(this, appWidgetId)
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        finish()
    }

    /** The phone's paired Bluetooth devices as (name, address), sorted by name. */
    @SuppressLint("MissingPermission") // without BLUETOOTH_CONNECT (Android 12+) this is empty, not a crash
    private fun bondedDevices(): List<Pair<String, String>> {
        val adapter = runCatching { getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter }.getOrNull()
            ?: return emptyList()
        if (!runCatching { adapter.isEnabled }.getOrDefault(false)) return emptyList()
        return runCatching { adapter.bondedDevices.orEmpty().map { (it.name ?: it.address) to it.address } }
            .getOrDefault(emptyList())
            .sortedBy { it.first.lowercase() }
    }
}
