package au.buzzmoody.overhead

import java.io.IOException
import org.json.JSONException
import org.json.JSONObject

/** A published version of the app, and where to download it. */
data class Release(val version: String, val address: String) {
    fun isNewerThan(installed: String): Boolean {
        val new = numbers(version) ?: return false
        val old = numbers(installed) ?: return false
        val first = new.zip(old).find { (a, b) -> a != b } ?: return false
        return first.first > first.second
    }

    companion object {
        const val LATEST = "https://api.github.com/repos/BuzzMoody/Overhead/releases/latest"
        private const val FILE = "Overhead.apk"

        /** Reads GitHub's answer. Gives null if the release doesn't have the app attached. */
        @Throws(IOException::class)
        fun parse(json: String): Release? = try {
            val release = JSONObject(json)
            val files = release.getJSONArray("assets")
            (0 until files.length()).map(files::getJSONObject).find { it.getString("name") == FILE }?.let {
                Release(release.getString("tag_name").removePrefix("v"), it.getString("browser_download_url"))
            }
        } catch (e: JSONException) {
            throw IOException("Couldn't read the release", e)
        }

        /** Versions always have three parts, like 0.2.0. */
        private fun numbers(version: String): List<Int>? =
            version.split(".").map { it.toIntOrNull() ?: return null }.takeIf { it.size == 3 }
    }
}
