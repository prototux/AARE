package net.prototux.aare.ui.home

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.audio.SoundOutput
import net.prototux.aare.cert.CertificateSetup
import net.prototux.aare.permissions.SetupChecklist
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.ui.CarPreviewActivity
import net.prototux.aare.ui.JoinCarWifiActivity
import net.prototux.aare.ui.Page
import net.prototux.aare.ui.Pill
import net.prototux.aare.ui.SetupSteps
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.lastOutput
import net.prototux.aare.ui.rememberSetupSteps
import net.prototux.aare.ui.startSafely

/**
 * The phone's first screen: AARE's name, one big card that says where things stand with one button for what's next,
 * and the four places people look for. Everything else is under All settings.
 */
@Composable
internal fun HomeScreen(settings: Settings, state: ProjectionService.State, refresh: Int, modifier: Modifier, recheck: () -> Unit, open: (Page) -> Unit) {
    val ctx = LocalContext.current
    val cars = remember(refresh, state.connected) { homeCars(settings.cars.knownCars, DashLayoutStore.fromJson(settings.dashboard.dashboardLayouts)) }
    val output = remember(refresh, state.connected) { lastOutput(ctx, settings) }
    val setup = rememberSetupSteps(state, refresh, output.throughCar, recheck) { open(Page.SOUND) }
    val now = homeState(state.connected, cars.size, setup.rows)
    val pluggedIn = remember(refresh, state.connected) { !state.connected && ProjectionService.attachedHeadUnit(ctx) != null }
    // With the cable in, Connect means the cable: one such button is enough.
    val waiting = rememberWaitingCar(settings.link.wireless, refresh).takeIf { !pluggedIn }
    val how = remember(refresh, state.connected, cars) {
        val known = KnownHeadUnits(ctx)
        howToConnect(settings.link.wireless, cars.flatMap { known.addressesOf(it.name) }.filter(BluetoothAdapter::checkBluetoothAddress).map(known::wirelessUse))
    }
    // By the name the car list has for it; the service's is longer (make, model and the head unit's).
    val inCar = remember(refresh, state.connected, state.headUnit) {
        if (!state.connected || state.headUnit.isBlank()) null
        else connectedCar(settings.cars.lastHeadUnit?.let { KnownHeadUnits(ctx).carName(it) } ?: state.headUnit, cars)
    }

    HomeHero(
        words = heroWords(now, state, cars, inCar, how, waiting, output, setup.certificate),
        cars = if (inCar != null) listOf(inCar) else cars,
        settings = settings,
        refresh = refresh,
        steps = (now as? HomeState.SetUp)?.let { it.step to it.steps },
        onOpenCar = { ctx.startSafely(CarPreviewActivity.intent(ctx, it?.key)) },
        modifier = modifier,
    ) {
        when (now) {
            is HomeState.SetUp ->
                if (now.next == SetupChecklist.Item.CERTIFICATE) CertificateButtons(setup)
                else HeroButton(R.string.home_continue) { setup.allow(now.next) }
            is HomeState.Fix -> HeroButton(fixButton(now.missing)) { setup.allow(now.missing) }
            // The car's screen still opens with a tap on its picture.
            is HomeState.Ready -> if (waiting != null) HeroButton(R.string.home_connect) { ProjectionService.startWireless(ctx, waiting.address, asked = true) }
                else HeroButton(R.string.home_see_car_screen) { ctx.startSafely(Intent(ctx, CarPreviewActivity::class.java)) }
            is HomeState.InCar -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (now.noSound) HeroButton(R.string.home_allow_sound) { setup.allow(SetupChecklist.Item.AUDIO) }
                HeroButton(R.string.setup_disconnect, quiet = now.noSound) { ProjectionService.disconnect(ctx) }
            }
        }
        // After the car ended the connection AARE may wait for this (CarSession.reconnectAfterGoodbye).
        if (pluggedIn) HeroButton(R.string.home_connect, quiet = true) { ProjectionService.probeUsb(ctx) }
        // Not beside the certificate step: one thing first, and Shizuku doesn't do that one.
        val certificateNext = (now as? HomeState.SetUp)?.next == SetupChecklist.Item.CERTIFICATE
        if (setup.shizuku && !state.connected && !certificateNext) HeroButton(R.string.home_allow_with_shizuku, quiet = true) { setup.allow(SetupChecklist.Item.SHIZUKU_GRANT) }
    }
}

/** The certificate step's buttons: the download, which also turns the daily update on, and the way past it. */
@Composable
private fun CertificateButtons(setup: SetupSteps) {
    val download = setup.certificate
    val running = download == CertificateSetup.Download.Running
    HeroButton(
        when {
            running -> R.string.cert_action_downloading
            download is CertificateSetup.Download.Failed -> R.string.cert_setup_retry
            else -> R.string.home_download_certificate
        },
        enabled = !running,
    ) { setup.allow(SetupChecklist.Item.CERTIFICATE) }
    // Not while it downloads: skipping wouldn't stop it, and it turns the update on.
    if (!running) HeroButton(R.string.home_skip, quiet = true) { setup.skipCertificate() }
}

/** AARE's name and the way to all settings. */
@Composable
internal fun HomeTop(onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        AareName(isSystemInDarkTheme(), Modifier.height(25.dp).semantics { heading() })
        IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, stringResource(R.string.settings_all_title)) }
    }
}

/** The four pages people look for, and the way to the rest. [tight]: a tile's words go next to its icon. */
@Composable
internal fun HomeTiles(tight: Boolean, open: (Page?) -> Unit) {
    val gap = if (tight) 8.dp else 12.dp
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (pair in listOf(Page.CAR_SCREEN to Page.APPS, Page.SOUND to Page.CARS)) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            for (p in pair.toList()) Tile(p, tight, Modifier.weight(1f)) { open(p) }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable { open(null) }.padding(horizontal = 18.dp, vertical = if (tight) 14.dp else 20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.settings_all_title), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun Tile(page: Page, tight: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val card = modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick)
    if (tight) Row(card.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(page.icon, null, tint = MaterialTheme.colorScheme.primary)
        TileName(stringResource(page.titleRes))
    } else Column(
        card.heightIn(min = 96.dp).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(page.icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(10.dp))
        TileName(stringResource(page.titleRes))
    }
}

/** On one line, a little smaller where a language has a long word for it: two lines, or a word cut in two, look broken. */
@Composable
private fun TileName(name: String) {
    val style = MaterialTheme.typography.titleMedium
    Text(name, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp))
}

/**
 * What the card can't say in two lines and was on the home screen before it: a car that isn't trusted yet, the last
 * error, what to do with the cable after a refused certificate, and a car that may be waiting to hear which phone this
 * is ([phoneAddressWanted], and [enterAddress] opens the setting for it).
 */
@Composable
internal fun ConnectionNotes(state: ProjectionService.State, phoneAddressWanted: Boolean, enterAddress: () -> Unit) {
    val ctx = LocalContext.current
    val trust = state.pendingTrust
    val wifi = state.joinByHand
    if (trust == null && wifi == null && state.lastError == null && state.replug == null && !phoneAddressWanted) return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.lastError?.let {
            Text(stringResource(R.string.setup_status_last_error, it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        state.replug?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (phoneAddressWanted) {
            Text(stringResource(R.string.home_phone_address_text), style = MaterialTheme.typography.bodyMedium)
            Pill(stringResource(R.string.home_phone_address_button), null, enterAddress)
        }
        // The same Trust as the notification's, for when notifications are off.
        if (trust != null) {
            Text(stringResource(R.string.notif_trust_reconnect_suffix, stringResource(R.string.notif_trust_warning)), style = MaterialTheme.typography.bodyMedium)
            val label = stringResource(if (trust.changed) R.string.setup_trust_new_cert else R.string.setup_trust_head_unit)
            Pill(stringResource(R.string.setup_trust_fingerprint_suffix, label, trust.fingerprint.take(16)), null) {
                ProjectionService.trust(ctx, trust.peerKey, trust.fingerprint)
            }
        }
        if (wifi != null) {
            Text(stringResource(R.string.join_wifi_text, wifi.ssid), style = MaterialTheme.typography.bodyMedium)
            Pill(stringResource(R.string.join_wifi_action), null) { ctx.startActivity(Intent(ctx, JoinCarWifiActivity::class.java)) }
        }
    }
}

/** The big card's title and the line under it. */
internal class HeroWords(val title: String, val text: String)

@Composable
private fun heroWords(
    now: HomeState, state: ProjectionService.State, cars: List<HomeCar>, inCar: HomeCar?, how: HowToConnect, waiting: WaitingCar?, output: SoundOutput,
    certificate: CertificateSetup.Download,
): HeroWords = when (now) {
    is HomeState.SetUp -> HeroWords(stringResource(R.string.home_set_up), stringResource(when (now.next) {
        SetupChecklist.Item.CERTIFICATE -> (certificate as? CertificateSetup.Download.Failed)?.message ?: R.string.home_next_certificate
        SetupChecklist.Item.NOTIFICATION_ACCESS -> R.string.home_next_notifications
        SetupChecklist.Item.AUDIO -> R.string.home_next_sound
        else -> R.string.home_next_permissions
    }))
    is HomeState.Fix -> when (now.missing) {
        SetupChecklist.Item.AUDIO -> HeroWords(stringResource(R.string.home_fix_sound), stringResource(R.string.home_fix_sound_text))
        SetupChecklist.Item.NOTIFICATION_ACCESS -> HeroWords(stringResource(R.string.home_fix_notifications), stringResource(R.string.home_fix_notifications_text))
        else -> HeroWords(stringResource(R.string.home_fix_permissions), stringResource(R.string.home_fix_permissions_text))
    }
    is HomeState.Ready -> {
        val busy = state.status.takeIf { state.running && it != stringResource(R.string.notif_status_not_connected) && it != ProjectionService.State().status }
        if (waiting != null) HeroWords(stringResource(R.string.home_ready_one, waiting.name), busy ?: stringResource(R.string.home_waits_for_tap))
        else when (now.cars) {
            0 -> HeroWords(stringResource(R.string.home_ready_first), busy ?: stringResource(R.string.home_plug_in_first))
            1 -> HeroWords(stringResource(R.string.home_ready_one, cars.first().name),
                busy ?: stringResource(howText(how, R.string.home_plug_in_or_start_one)))
            else -> HeroWords(stringResource(R.string.home_ready_several),
                busy ?: stringResource(howText(how, R.string.home_plug_in_or_start_several)))
        }
    }
    is HomeState.InCar -> {
        val link = stringResource(if (isCable(state.transport)) R.string.home_by_cable else R.string.home_wireless)
        val sound = stringResource(when {
            now.noSound -> R.string.home_sound_missing
            output == SoundOutput.CAR -> R.string.home_sound_in_car
            output == SoundOutput.BLUETOOTH -> R.string.home_sound_bluetooth
            else -> R.string.home_sound_phone
        })
        HeroWords(if (inCar == null) state.status else stringResource(R.string.home_connected_to, inCar.name), "$link $sound")
    }
}

private fun howText(how: HowToConnect, start: Int): Int = when (how) {
    HowToConnect.CABLE -> R.string.home_plug_in
    HowToConnect.CABLE_OR_START -> start
    HowToConnect.CABLE_OR_ASK -> R.string.home_plug_in_or_ask
}

private fun fixButton(missing: SetupChecklist.Item): Int = when (missing) {
    SetupChecklist.Item.AUDIO -> R.string.home_allow_sound
    SetupChecklist.Item.NOTIFICATION_ACCESS -> R.string.home_allow_notifications
    else -> R.string.home_allow
}
