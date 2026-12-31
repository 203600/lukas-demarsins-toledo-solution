package toledosolution

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import toledosolution.data.AppUpdate
import toledosolution.data.Updater
import java.io.IOException

class UpdateTest {
    private val sum = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"

    private fun release(url: String, digest: String) =
        """{"tag_name":"v0.3.0","assets":[{"name":"Toledo-solution.msi.sha256"},{"name":"Toledo-solution.msi","browser_download_url":"$url","digest":"$digest"}]}"""

    @Test fun `only takes an installer from this app's own releases that it can check`() {
        val url = "${AppUpdate.REPOSITORY}/releases/download/v0.3.0/Toledo-solution.msi"
        assertEquals(AppUpdate("0.3.0", AppUpdate.Installer(url, sum)), AppUpdate.parse(release(url, "sha256:$sum"), "0.2.8"))
        assertNull(AppUpdate.parse(release(url, "sha256:$sum"), "0.3.0"))
        assertEquals(AppUpdate("0.3.0"), AppUpdate.parse(release("https://example.org/Toledo-solution.msi", "sha256:$sum"), "0.2.8"))
        assertEquals(AppUpdate("0.3.0"), AppUpdate.parse(release(url, ""), "0.2.8"))
    }

    @Test fun `refuses a file that isn't the right one`() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val address = server.url("/x.msi").toString()
            val steps = mutableListOf<Int>()
            server.enqueue(MockResponse().setBody("hello"))
            val file = Updater.download(AppUpdate.Installer(address, sum), steps::add)
            assertEquals("hello", file.readText())
            assertEquals(100, steps.last())
            file.parentFile.deleteRecursively()
            server.enqueue(MockResponse().setBody("other"))
            assertTrue(runCatching { Updater.download(AppUpdate.Installer(address, sum)) {} }.exceptionOrNull() is IOException)
            server.enqueue(MockResponse().setResponseCode(404))
            assertTrue(runCatching { Updater.download(AppUpdate.Installer(address, sum)) {} }.exceptionOrNull() is IOException)
        } finally {
            server.shutdown()
        }
    }
}
