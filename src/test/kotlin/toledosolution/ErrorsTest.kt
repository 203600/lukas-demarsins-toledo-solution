package toledosolution

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ErrorsTest {
    @Test fun `the log has the place but not the message`() {
        val text = Errors.describe(IllegalStateException("https://example.org/r0123456", IOException("secret")))
        assertTrue(text, "java.lang.IllegalStateException" in text && "java.io.IOException" in text && "ErrorsTest" in text)
        assertFalse(text, "r0123456" in text || "secret" in text)
    }
}
