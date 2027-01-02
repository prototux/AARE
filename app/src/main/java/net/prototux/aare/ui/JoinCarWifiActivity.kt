package net.prototux.aare.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.provider.Settings
import android.widget.Toast
import net.prototux.aare.R
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.service.WifiToJoin

/**
 * Copies the password of the car's Wi-Fi and opens Android's Wi-Fi settings, for a phone that can't
 * join it by itself (#347). Draws nothing. Back from the settings it has AARE connect, which uses the
 * network the phone is on by then.
 */
class JoinCarWifiActivity : Activity() {
    /** The settings were opened over this one. */
    private var left = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) { left = true; return }
        // Joined or forgotten since the offer.
        val wifi = ProjectionService.state.value.joinByHand ?: return finish()
        copy(wifi)
        if (!startSafely(Intent(Settings.ACTION_WIFI_SETTINGS), fallback = Intent(Settings.ACTION_SETTINGS))) finish()
    }

    override fun onPause() {
        super.onPause()
        left = true
    }

    override fun onResume() {
        super.onResume()
        if (!left || isFinishing) return
        ProjectionService.joinedByHand(this)
        finish()
    }

    private fun copy(wifi: WifiToJoin) {
        val clip = ClipData.newPlainText(getString(R.string.join_wifi_clip), wifi.password)
        // Keyboards and Android's own preview don't show a clip marked like this, where they know the mark.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
        Toast.makeText(this, getString(R.string.join_wifi_copied, wifi.ssid), Toast.LENGTH_LONG).show()
    }
}
