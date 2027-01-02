package net.prototux.aare.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import net.prototux.aare.R
import net.prototux.aare.link.UntrustedCar
import net.prototux.aare.ui.JoinCarWifiActivity
import net.prototux.aare.ui.MainActivity
import net.prototux.aare.ui.Page

/**
 * What [ProjectionService] shows among the phone's notifications: its ongoing one, and the prompts
 * about certificates. [connected] and [consentHeld] are what the service holds at that moment, and
 * [replug] what to do with the cable, shown instead of the status ([ReplugNotice]).
 */
internal class ServiceNotifications(
    private val context: Context,
    private val connected: () -> Boolean,
    private val consentHeld: () -> Boolean,
    private val replug: () -> String?,
) {
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    fun ongoing(text: String): Notification =
        ongoing(context, replug() ?: text, keepingConsent = !connected() && consentHeld(), connected = connected())

    fun showOngoing(text: String) {
        manager.notify(ONGOING_ID, ongoing(text))
    }

    /** The service is gone: nothing is ongoing, even if something was shown while it stopped. */
    fun clearOngoing() {
        manager.cancel(ONGOING_ID)
    }

    /**
     * Asks the user to trust a head unit certificate the phone refused; they reconnect after.
     * Open-source and Google's desktop head units ship certificates whose private keys are
     * public: once trusted, anyone holding that key can pose as that head unit (notif_trust_warning).
     */
    fun askTrust(refusal: UntrustedCar) {
        val trust = PendingIntent.getBroadcast(context, TrustReceiver.NOTIFICATION_ID,
            Intent(context, TrustReceiver::class.java)
                .putExtra(TrustReceiver.EXTRA_PEER_KEY, refusal.peerKey)
                .putExtra(TrustReceiver.EXTRA_SHA256, refusal.fingerprint),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = context.getString(R.string.notif_untrusted_message, refusal.fingerprint.take(16), context.getString(R.string.notif_trust_warning))
        manager.notify(TrustReceiver.NOTIFICATION_ID, builder(context)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (refusal.changed) context.getString(R.string.notif_cert_changed_title) else context.getString(R.string.notif_new_head_unit_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, context.getString(R.string.notif_action_trust), trust).build())
            .build())
    }

    /**
     * The certificate-download prompt and its progress/result. [retry] adds a Download action, for
     * the first offer and after a failed attempt; the progress and success notices are plain.
     */
    fun certificate(title: String, text: String, retry: Boolean) {
        val builder = builder(context)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(!retry)
        if (retry) {
            val download = PendingIntent.getService(context, CERTIFICATE_ID,
                Intent(context, ProjectionService::class.java).setAction(ProjectionService.ACTION_DOWNLOAD_CERT),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            builder.addAction(Notification.Action.Builder(null, context.getString(R.string.notif_action_download_cert), download).build())
        }
        manager.notify(CERTIFICATE_ID, builder.build())
    }

    /**
     * Android didn't join the car's Wi-Fi: [JoinCarWifiActivity] copies its password and opens the
     * Wi-Fi settings. The password stays in [ProjectionService.State], out of the intent.
     */
    fun offerJoinByHand(wifi: WifiToJoin) {
        val join = PendingIntent.getActivity(context, JOIN_BY_HAND_ID, Intent(context, JoinCarWifiActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = context.getString(R.string.join_wifi_text, wifi.ssid)
        manager.notify(JOIN_BY_HAND_ID, builder(context)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.join_wifi_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(join)
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, context.getString(R.string.join_wifi_action), join).build())
            .build())
    }

    /** Connected, failed for another reason, or the service and with it the password are gone. */
    fun clearJoinByHand() {
        manager.cancel(JOIN_BY_HAND_ID)
    }

    companion object {
        const val CHANNEL = "connection"
        private const val CHANNEL_WAITING = "waiting"
        /** The ongoing notification's, shared by [LocationBridgeService]. */
        const val ONGOING_ID = 1
        // 3 = trust prompt (TrustReceiver), 5 = CertificateUpdates, 6 = VoipCalls.
        private const val CAR_NEARBY_ID = 2
        private const val CERTIFICATE_ID = 4
        // 6 = VoipCalls.
        private const val PHONE_ADDRESS_ID = 7
        private const val JOIN_BY_HAND_ID = 8

        /**
         * The service's ongoing notification showing [text]. [keepingConsent]: no car, only a
         * screen-capture consent kept, which lives as long as the service: it says why it stays.
         * [connected]: Disconnect ends the drive but keeps the consent; waiting, Stop releases it. Only
         * the kept consent goes on the minimised [CHANNEL_WAITING]: "reconnecting" or "waiting for
         * USB" stay on the normal channel, where the user sees them.
         */
        private fun ongoing(context: Context, text: String, keepingConsent: Boolean, connected: Boolean): Notification {
            val shown = if (keepingConsent) context.getString(R.string.notif_keeping_consent_suffix, text) else text
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val action = if (connected) ProjectionService.ACTION_DISCONNECT else ProjectionService.ACTION_STOP
            val stop = PendingIntent.getService(context, if (connected) 5 else 1, Intent(context, ProjectionService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
            return builder(context, if (keepingConsent) CHANNEL_WAITING else CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(shown)
                .setStyle(Notification.BigTextStyle().bigText(shown))
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(Notification.Action.Builder(null, context.getString(if (connected) R.string.notif_action_disconnect else R.string.notif_action_stop), stop).build())
                .build()
        }

        /**
         * The ongoing notification as the service shows it now, for [LocationBridgeService], which
         * runs in the foreground with the same one (same [ONGOING_ID]) so there is never a second.
         */
        fun current(context: Context): Notification {
            ensureChannel(context)
            val s = ProjectionService.state.value
            return ongoing(context, s.replug ?: s.status, keepingConsent = !s.connected && s.audioCapture, connected = s.connected)
        }

        /** A car is nearby and Android didn't let AARE start by itself: a tap sends [start] to the service. */
        @RequiresApi(Build.VERSION_CODES.O)
        fun carNearby(context: Context, start: Intent) {
            ensureChannel(context)
            val pi = PendingIntent.getForegroundService(context, CAR_NEARBY_ID, start, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            context.getSystemService(NotificationManager::class.java).notify(CAR_NEARBY_ID, builder(context).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notif_car_nearby_title)).setContentText(context.getString(R.string.notif_car_nearby_text)).setContentIntent(pi).setAutoCancel(true).build())
        }

        private val _phoneAddressWanted = MutableStateFlow(false)
        /** [askPhoneAddress] stands. Also for the home screen: Android folds AARE's notifications into one, and a tap on that only opens AARE. */
        val phoneAddressWanted: StateFlow<Boolean> = _phoneAddressWanted

        /** The car doesn't show the picture and may be waiting to hear which phone this is: a tap opens the setting for it. */
        fun askPhoneAddress(context: Context) {
            _phoneAddressWanted.value = true
            ensureChannel(context)
            val open = PendingIntent.getActivity(context, PHONE_ADDRESS_ID,
                MainActivity.openSetting(context, Page.CONNECTION, R.string.setup_bt_address_label), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val text = context.getString(R.string.notif_phone_address_text)
            context.getSystemService(NotificationManager::class.java).notify(PHONE_ADDRESS_ID, builder(context).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notif_phone_address_title)).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build())
        }

        fun phoneAddressNotNeeded(context: Context) {
            _phoneAddressWanted.value = false
            context.getSystemService(NotificationManager::class.java).cancel(PHONE_ADDRESS_ID)
        }

        /** Ensures [CHANNEL] and [CHANNEL_WAITING] exist: a no-op below Android 8, which has no notification channels. */
        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(NotificationManager::class.java)
                nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.notif_channel_connection), NotificationManager.IMPORTANCE_LOW))
                // Waiting between drives (holding the screen-capture consent): minimised, no status bar
                // icon. Android still lists the service under Active apps, where it can be stopped.
                nm.createNotificationChannel(NotificationChannel(CHANNEL_WAITING, context.getString(R.string.notif_channel_waiting), NotificationManager.IMPORTANCE_MIN)
                    .apply { setShowBadge(false) })
            }
        }

        /**
         * A builder for a notification on [channel]: its own channel from Android 8, so the user can
         * mute connection notices separately in system settings; the deprecated low-priority builder
         * below that, where there are no channels to split them out into.
         */
        @Suppress("DEPRECATION")
        fun builder(context: Context, channel: String = CHANNEL): Notification.Builder =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(context, channel)
            else Notification.Builder(context).setPriority(Notification.PRIORITY_LOW)
    }
}
