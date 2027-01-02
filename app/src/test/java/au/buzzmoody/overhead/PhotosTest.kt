package au.buzzmoody.overhead

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PhotosTest {
    @Test
    fun `reads where the photo is and who took it`() {
        val photo = Photos.parse(
            """{"hex":"4010EE","images":{"full":"https://hexdb.io/a.jpg","thumbnail":"https://hexdb.io/b.jpg",
            "photographer":"A Person","link":"https://example.com/photo"}}""",
        )
        assertEquals(Photo("https://hexdb.io/b.jpg", "A Person", "https://example.com/photo"), photo)
    }

    @Test
    fun `copes without a photo or a name`() {
        assertNull(Photos.parse("""{"hex":"4010EE","images":null}"""))
        assertNull(Photos.parse("""{"hex":"4010EE","images":{"full":null,"thumbnail":"http://hexdb.io/b.jpg"}}"""))
        assertEquals(
            Photo("https://hexdb.io/b.jpg", null, null),
            Photos.parse("""{"images":{"full":null,"thumbnail":"https://hexdb.io/b.jpg","photographer":null,"link":null}}"""),
        )
        assertEquals(
            Photo("https://hexdb.io/a.jpg", null, null),
            Photos.parse("""{"images":{"full":"https://hexdb.io/a.jpg","thumbnail":null}}"""),
        )
        assertThrows(IOException::class.java) { Photos.parse("<html>") }
    }
}
