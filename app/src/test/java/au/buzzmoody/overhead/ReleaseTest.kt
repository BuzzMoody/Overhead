package au.buzzmoody.overhead

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    @Test
    fun `reads the version and where to get it`() {
        val release = Release.parse(
            """{"tag_name":"v0.2.0","assets":[{"name":"notes.txt","browser_download_url":"https://example.com/notes.txt"},
            {"name":"Overhead.apk","browser_download_url":"https://example.com/Overhead.apk"}]}""",
        )
        assertEquals(Release("0.2.0", "https://example.com/Overhead.apk"), release)
    }

    @Test
    fun `copes without the app or a proper answer`() {
        assertNull(Release.parse("""{"tag_name":"v0.2.0","assets":[]}"""))
        assertThrows(IOException::class.java) { Release.parse("""{"message":"Not Found"}""") }
        assertThrows(IOException::class.java) { Release.parse("<html>") }
    }

    @Test
    fun `only a higher version is newer`() {
        fun newer(version: String, installed: String) = Release(version, "").isNewerThan(installed)
        assertTrue(newer("0.1.1", "0.1.0"))
        assertTrue(newer("0.10.0", "0.9.9"))
        assertTrue(newer("1.0.0", "0.9.9"))
        assertFalse(newer("0.1.0", "0.1.0"))
        assertFalse(newer("0.1.9", "0.2.0"))
        assertFalse(newer("next", "0.1.0"))
        assertFalse(newer("0.2", "0.1.0"))
    }
}
