package net.prototux.aare.audio

import android.content.AttributionSource
import android.content.Context
import android.os.Build
import android.os.Process
import androidx.annotation.RequiresApi

/**
 * Android 12+ needs the recording attributed to the shell. This class is only loaded by name from
 * [ShellAudioService.shellContext] on API 31+, so Android 10 never resolves [AttributionSource].
 */
@RequiresApi(Build.VERSION_CODES.S)
internal class ShellAttributionContext(base: Context) : ShellAudioService.ShellContext(base) {
    override fun getAttributionSource(): AttributionSource =
        AttributionSource.Builder(Process.myUid()).setPackageName("com.android.shell").build()
}
