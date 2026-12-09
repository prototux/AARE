package net.prototux.aare.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import net.prototux.aare.home.HomeHttp
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * Plays a Jellyfin stream over HTTP like ExoPlayer's own data source, but follows redirects only on
 * the same host and never from https down to http, as the API calls do ([UrlJellyfinHttp]): the
 * sign-in header goes with every request, and a redirect to another server must not take it there.
 * Each hop is checked with [HomeNetwork.requireHomeAddress] too.
 */
@UnstableApi
class SameHostHttpDataSource(
    private val headers: Map<String, String>,
    private val allowLanHttp: Boolean,
) : BaseDataSource(/* isNetwork = */ true) {

    class Factory(private val headers: Map<String, String>, private val allowLanHttp: Boolean) : DataSource.Factory {
        override fun createDataSource(): DataSource = SameHostHttpDataSource(headers, allowLanHttp)
    }

    private var connection: HttpURLConnection? = null
    private var input: InputStream? = null
    private var uri: Uri? = null
    private var remaining = C.LENGTH_UNSET.toLong()
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val (c, at) = try {
            connect(URL(dataSpec.uri.toString()), headers + dataSpec.httpRequestHeaders, range(dataSpec.position, dataSpec.length), allowLanHttp)
        } catch (e: RedirectRefused) {
            throw HttpDataSource.HttpDataSourceException(e.message ?: "redirect refused", e, dataSpec,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, HttpDataSource.HttpDataSourceException.TYPE_OPEN)
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(e, dataSpec, HttpDataSource.HttpDataSourceException.TYPE_OPEN)
        }
        val code = c.responseCode
        if (code !in 200..299) {
            val fields = c.headerFields.filterKeys { it != null }
            c.disconnect()
            throw HttpDataSource.InvalidResponseCodeException(code, c.responseMessage, null, fields, dataSpec, ByteArray(0))
        }
        connection = c
        uri = Uri.parse(at.toString())
        val stream = c.inputStream
        input = stream
        // A server that ignored the range answers 200 from the start: skip to the position.
        if (code == 200 && dataSpec.position > 0) skipFully(stream, dataSpec.position, dataSpec)
        val length = c.getHeaderField("Content-Length")?.toLongOrNull()
        remaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            length == null -> C.LENGTH_UNSET.toLong()
            code == 200 -> (length - dataSpec.position).coerceAtLeast(0)
            else -> length
        }
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val want = if (remaining == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), remaining).toInt()
        val n = (input ?: return C.RESULT_END_OF_INPUT).read(buffer, offset, want)
        if (n == -1) return C.RESULT_END_OF_INPUT
        if (remaining != C.LENGTH_UNSET.toLong()) remaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun getResponseHeaders(): Map<String, List<String>> = connection?.headerFields?.filterKeys { it != null }.orEmpty()

    override fun close() {
        try {
            input?.close()
        } catch (_: IOException) {
        } finally {
            connection?.disconnect()
            input = null
            connection = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    private fun skipFully(stream: InputStream, bytes: Long, dataSpec: DataSpec) {
        var left = bytes
        val scratch = ByteArray(8192)
        while (left > 0) {
            val n = stream.read(scratch, 0, minOf(scratch.size.toLong(), left).toInt())
            if (n == -1) throw HttpDataSource.HttpDataSourceException(dataSpec,
                PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE, HttpDataSource.HttpDataSourceException.TYPE_OPEN)
            left -= n
        }
    }

    /** A redirect to another host, or from https to http. */
    class RedirectRefused(message: String) : IOException(message)

    companion object {
        private const val MAX_REDIRECTS = 3

        /** The Range header for [position] and [length] (C.LENGTH_UNSET: to the end), or null for the whole resource. */
        internal fun range(position: Long, length: Long): String? = when {
            position == 0L && length == C.LENGTH_UNSET.toLong() -> null
            length == C.LENGTH_UNSET.toLong() -> "bytes=$position-"
            else -> "bytes=$position-${position + length - 1}"
        }

        /**
         * Opens [url] with [headers], following up to [MAX_REDIRECTS] redirects on the same host
         * ([HomeHttp.redirectAllowed]); every hop is checked with [HomeNetwork.requireHomeAddress].
         * Returns the connection, its response not yet read past the status, and where it ended up.
         */
        internal fun connect(
            url: URL,
            headers: Map<String, String>,
            range: String?,
            allowLanHttp: Boolean,
            lookup: (String) -> Array<InetAddress> = InetAddress::getAllByName,
        ): Pair<HttpURLConnection, URL> {
            var current = url
            for (hop in 0..MAX_REDIRECTS) {
                HomeNetwork.requireHomeAddress(current, allowLanHttp, lookup)
                val c = current.openConnection() as HttpURLConnection
                c.instanceFollowRedirects = false
                c.connectTimeout = 8_000
                c.readTimeout = 15_000
                headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                if (range != null) c.setRequestProperty("Range", range)
                // Content-Length must be the bytes read.
                c.setRequestProperty("Accept-Encoding", "identity")
                val code = c.responseCode
                if (code in 300..399 && code != 304) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    val next = loc?.let { runCatching { URL(current, it) }.getOrNull() }
                    if (next == null || !HomeHttp.redirectAllowed(current, next)) throw RedirectRefused("redirect to another host or to plain http refused")
                    current = next
                    continue
                }
                return c to current
            }
            throw IOException("too many redirects")
        }
    }
}
