package au.buzzmoody.overhead

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URISyntaxException

private const val TIMEOUT_MS = 10_000
private const val USER_AGENT = "Overhead (a personal Android app)"

/** Fetches an address, or gives null if there's nothing there. Blocks, so call it off the main thread. */
@Throws(IOException::class)
fun fetch(address: String, maxBytes: Int = 2_000_000): ByteArray? = read(address) { input, _ ->
    input.readNBytes(maxBytes + 1).also { if (it.size > maxBytes) throw IOException("The answer from $address was too long") }
}

/** Like [fetch], but for things too big to hold at once. Also gives the size, or -1 if it isn't known. */
@Throws(IOException::class)
fun <T : Any> read(address: String, use: (InputStream, Long) -> T): T? {
    val uri = try {
        URI(address)
    } catch (e: URISyntaxException) {
        throw IOException("Not an address", e)
    }
    if (uri.scheme != "https") throw IOException("Not a secure address")
    val connection = uri.toURL().openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("User-Agent", USER_AGENT)
        if (connection.responseCode == HttpURLConnection.HTTP_NOT_FOUND) return null
        if (connection.responseCode != HttpURLConnection.HTTP_OK) {
            throw IOException("${uri.host} answered ${connection.responseCode}")
        }
        return connection.inputStream.use { use(it, connection.contentLengthLong) }
    } finally {
        connection.disconnect()
    }
}
