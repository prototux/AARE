package net.prototux.aare.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import net.prototux.aare.R
import net.prototux.aare.service.ProjectionService

/**
 * Home-screen widget that starts the wireless connection to one chosen Bluetooth car (in practice
 * the wireless Android Auto adapter in the car). Each widget has its own target, so a driver with
 * two cars can place one widget per car.
 *
 * The widget only starts [ProjectionService], which runs the usual Bluetooth bootstrap, Wi-Fi join
 * and retries. Added through [CarWidgetConfigureActivity], which stores the target under the
 * widget id; [onReceive] handles the tap.
 */
class CarWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) update(context, appWidgetManager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_CONNECT) {
            val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            val address = address(context, id)
            if (address != null) {
                ProjectionService.startWireless(context, address)
            } else {
                // Configured before, but the choice is gone: send the driver to the app instead.
                runCatching {
                    context.startActivity(Intent(context, net.prototux.aare.ui.MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val edit = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        for (id in appWidgetIds) edit.remove(nameKey(id)).remove(addressKey(id))
        edit.apply()
    }

    companion object {
        /** Explicit broadcast from the widget's tap. */
        const val ACTION_CONNECT = "net.prototux.aare.widget.CONNECT"
        private const val PREFS = "car_widget"

        private fun nameKey(id: Int) = "name_$id"
        private fun addressKey(id: Int) = "address_$id"

        /** The Bluetooth address this widget connects to, or null if it was never configured. */
        fun address(context: Context, id: Int): String? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(addressKey(id), null)

        /** The name written for this widget's button, or null before it was configured. */
        fun label(context: Context, id: Int): String? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(nameKey(id), null)

        /** Remembers a widget's target and redraws it. */
        fun save(context: Context, id: Int, name: String, address: String) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(nameKey(id), name)
                .putString(addressKey(id), address)
                .apply()
        }

        /** Redraws one widget from what was stored for it. */
        fun update(context: Context, id: Int) {
            update(context, AppWidgetManager.getInstance(context), id)
        }

        private fun update(context: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_car)
            val title = label(context, id)
            val target = address(context, id)
            views.setTextViewText(R.id.widget_title, title ?: context.getString(R.string.widget_car_default_title))
            // A button with the car's name: the subtitle only appears when the pairing is gone.
            val missing = target != null && !bonded(context, target)
            views.setViewVisibility(R.id.widget_subtitle, if (missing) View.VISIBLE else View.GONE)
            if (missing) views.setTextViewText(R.id.widget_subtitle, context.getString(R.string.widget_car_unpaired))
            val tap = Intent(context, CarWidgetProvider::class.java)
                .setAction(ACTION_CONNECT)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            views.setOnClickPendingIntent(R.id.widget_root,
                PendingIntent.getBroadcast(context, id, tap, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(id, views)
        }

        /** Whether [address] is still paired; false when it can't be read (no Bluetooth permission). */
        @SuppressLint("MissingPermission")
        private fun bonded(context: Context, address: String): Boolean = runCatching {
            val adapter = context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter ?: return@runCatching false
            adapter.bondedDevices.orEmpty().any { it.address.equals(address, ignoreCase = true) }
        }.getOrDefault(false)
    }
}
