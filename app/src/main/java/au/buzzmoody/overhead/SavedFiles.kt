package au.buzzmoody.overhead

import java.io.File
import java.io.IOException
import java.time.Duration

/** Files from the internet that are kept on the phone, so that each one is only fetched again after a while. */
class SavedFiles(
    private val folder: File,
    private val keepFor: Duration,
    private val get: (String) -> ByteArray? = { fetch(it) },
) {
    /** Gives null if there's nothing at that address. Blocks, so call it off the main thread. */
    @Synchronized
    @Throws(IOException::class)
    fun read(address: String, name: String): ByteArray? {
        val saved = File(folder, name)
        val age = Duration.ofMillis(System.currentTimeMillis() - saved.lastModified())
        val bytes = if (saved.exists() && age < keepFor) {
            saved.readBytes()
        } else {
            try {
                // An empty file remembers that there isn't one, so it isn't asked for again each time.
                (get(address) ?: ByteArray(0)).also {
                    folder.mkdirs()
                    saved.writeBytes(it)
                }
            } catch (e: IOException) {
                if (saved.exists()) saved.readBytes() else throw e
            }
        }
        return bytes.takeIf { it.isNotEmpty() }
    }
}
