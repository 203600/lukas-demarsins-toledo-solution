package toledosolution

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import toledosolution.data.Libraries
import java.io.IOException

class ErrorsTest {
    @Test fun `the log has the place but not the message`() {
        val text = Errors.describe(IllegalStateException("https://example.org/r0123456", IOException("secret")))
        assertTrue(text, "java.lang.IllegalStateException" in text && "java.io.IOException" in text && "ErrorsTest" in text)
        assertFalse(text, "r0123456" in text || "secret" in text)
    }

    /** This goes over a real connection, because the installed app once missed a part of Java for it. */
    @Test fun `the libraries load over the network`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""[{"afk":"agora","occupancy":"12","zitjes":"500","hours":[]}]"""))
            assertEquals(12, Libraries.load(feed = server.url("/").toString()).single().people)
        }
    }
}
