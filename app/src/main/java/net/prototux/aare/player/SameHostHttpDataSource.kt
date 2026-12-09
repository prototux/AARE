package net.prototux.aare.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import net.prototux.aare.home.HomeHttp
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * Plays a Jellyfin stream over HTTP like ExoPlayer's own data source, but only from the Jellyfin
 * server ([origin]): the sign-in header goes with every request, so neither a URL in a playlist nor
 * a redirect may take it to another host, or from https down to http ([HomeHttp.redirectAllowed],
 * as the API calls do in [UrlJellyfinHttp]). Each hop is checked with [HomeNetwork.requireHomeAddress] too.
 */
@UnstableApi
class SameHostHttpDataSource(
    private val headers: Map<String, String>,
    private val origin: URL,
    private val allowLanHttp: Boolean,
) : BaseDataSource(/* isNetwork = */ true) {

    class Factory(private val headers: Map<String, String>, private val origin: URL, private val allowLanHttp: Boolean) : DataSource.Factory {
        override fun createDataSource(): DataSource = SameHostHttpDataSource(headers, origin, allowLanHttp)
    }

    private var connection: HttpURLConnection? = null
    private var input: InputStream? = null
    private var uri: Uri? = null
    private var remaining = C.LENGTH_UNSET.toLong()
    private var opened = false
    private var spec: DataSpec? = null

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        spec = dataSpec
        transferInitializing(dataSpec)
        val (c, at) = try {
            val requested = URL(dataSpec.uri.toString())
            // A playlist naming another server: the sign-in doesn't go there.
            if (!HomeHttp.redirectAllowed(origin, requested)) throw RedirectRefused("a URL on another server or over plain http refused")
            connect(requested, headers + dataSpec.httpRequestHeaders, range(dataSpec.position, dataSpec.length), allowLanHttp)
        } catch (e: RedirectRefused) {
            throw HttpDataSource.HttpDataSourceException(e.message ?: "refused", e, dataSpec,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, HttpDataSource.HttpDataSourceException.TYPE_OPEN)
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(e, dataSpec, HttpDataSource.HttpDataSourceException.TYPE_OPEN)
        }
        try {
            val code = c.responseCode
            if (code == 416 && dataSpec.position > 0) {
                // Asked from past the end (a seek or probe there): out of range, which ExoPlayer handles.
                throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            }
            if (code !in 200..299) {
                throw HttpDataSource.InvalidResponseCodeException(code, c.responseMessage, null,
                    c.headerFields.filterKeys { it != null }, dataSpec, ByteArray(0))
            }
            uri = Uri.parse(at.toString())
            val stream = c.inputStream
            // A server that ignored the range answers 200 from the start: skip to the position.
            if (code == 200 && dataSpec.position > 0) skipFully(stream, dataSpec.position, dataSpec)
            val length = c.getHeaderField("Content-Length")?.toLongOrNull()
            val available = when {
                length == null -> C.LENGTH_UNSET.toLong()
                code == 200 -> (length - dataSpec.position).coerceAtLeast(0)
                else -> length
            }
            remaining = when {
                dataSpec.length == C.LENGTH_UNSET.toLong() -> available
                available == C.LENGTH_UNSET.toLong() -> dataSpec.length
                else -> minOf(dataSpec.length, available)
            }
            connection = c
            input = stream
        } catch (e: IOException) {
            c.disconnect()
            if (e is DataSourceException) throw e
            throw HttpDataSource.HttpDataSourceException.createForIOException(e, dataSpec, HttpDataSource.HttpDataSourceException.TYPE_OPEN)
        }
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val want = if (remaining == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), remaining).toInt()
        val stream = input ?: return C.RESULT_END_OF_INPUT
        val n = try {
            stream.read(buffer, offset, want)
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(e, spec ?: throw e, HttpDataSource.HttpDataSourceException.TYPE_READ)
        }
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
            spec = null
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
