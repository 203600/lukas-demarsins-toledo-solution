package toledosolution

import toledosolution.data.Disk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import toledosolution.data.Archive
import toledosolution.data.KuLoket
import toledosolution.data.Opener
import toledosolution.data.Toledo
import toledosolution.web.Cookie
import toledosolution.web.CookieJar
import toledosolution.web.Vault
import toledosolution.web.loginFinished
import toledosolution.web.opensInApp
import java.io.File

/** Logins only go where they belong, and nothing stays that shouldn't. */
class SafetyTest {
    @get:Rule val folder = TemporaryFolder()

    /** Not encryption, but enough to see that the file isn't plain text. */
    private object Mirror : Vault {
        override fun lock(data: ByteArray) = data.reversedArray()
        override fun unlock(data: ByteArray) = data.reversedArray()
    }

    private fun cookie(name: String, domain: String, path: String = "/", secure: Boolean = true, expires: Double? = null) = Cookie(name, "secret", domain, path, secure, true, 0, expires)

    @Test fun `a cookie only goes to its own site`() {
        val jar = CookieJar(folder.root.resolve("logins"), Mirror) { true }
        jar.replaceAll(listOf(
            cookie("toledo", "ultra.edu.kuleuven.cloud"), cookie("all", ".kuleuven.be"), cookie("login", "idp.kuleuven.be", "/idp"),
            cookie("old", ".kuleuven.be", expires = 1000.0), cookie("other", ".example.org"), cookie("trick", ".notkuleuven.be"),
        ))
        assertEquals("toledo=secret", jar.header("https://ultra.edu.kuleuven.cloud/learn/api"))
        assertNull(jar.header("http://ultra.edu.kuleuven.cloud/learn/api"))
        assertNull(jar.header("https://ultra.edu.kuleuven.cloud.example.org/"))
        assertNull(jar.header("https://a.ultra.edu.kuleuven.cloud/"))
        assertEquals("login=secret; all=secret", jar.header("https://idp.kuleuven.be/idp/profile"))
        assertEquals("all=secret", jar.header("https://idp.kuleuven.be/idpother"))
        assertNull(jar.header("https://example.org/"))
        assertNull(jar.header("https://notkuleuven.be/"))
    }

    @Test fun `logins are stored encrypted, only on the student's own computer`() {
        val file = folder.root.resolve("logins")
        var own = false
        val jar = CookieJar(file, Mirror) { own }
        jar.replaceAll(listOf(cookie("a", ".kuleuven.be")))
        assertFalse(file.exists())
        own = true
        jar.replaceAll(listOf(cookie("a", ".kuleuven.be")))
        assertFalse("secret" in file.readText())
        assertEquals(jar.all, CookieJar(file, Mirror) { true }.all)
        jar.clear()
        assertFalse(file.exists())
        assertNull(jar.header("https://www.kuleuven.be/"))
    }

    @Test fun `erases everything, also after a crash`() {
        val app = folder.newFolder("app")
        File(app, "data/toledo/files").mkdirs()
        File(app, "data/toledo/files/grades.json").writeText("14 / 20")
        File(app, Wipe.LOCK).createNewFile()
        Wipe(app).run()
        assertTrue(File(app, "data").exists())
        Wipe(app).wanted = true
        // The app starts again.
        Wipe(app).run()
        assertEquals(listOf(Wipe.LOCK), app.list()!!.toList())
    }

    @Test fun `file names can't leave the folder or hide what they are`() {
        assertEquals(".._.._evil.exe", Toledo.safeName("../../evil.exe"))
        assertEquals("C__a.pdf", Toledo.safeName("C:\\a.pdf"))
        assertEquals("slides_fdp.exe", Toledo.safeName("slides\u202Efdp.exe"))
        assertEquals("a.exe", Toledo.safeName("a.exe. ."))
        assertEquals("_CON.pdf", Toledo.safeName("CON.pdf"))
        assertEquals("file", Toledo.safeName(".."))
        assertEquals("a.pdf_Zone.Identifier", Toledo.safeName("a.pdf:Zone.Identifier"))
    }

    @Test fun `only documents open by themselves`() {
        for (name in listOf("a.pdf", "a.DOCX", "a.mp4", "a.zip")) assertTrue(name, Opener.isDocument(name))
        for (name in listOf("a.exe", "a.pdf.exe", "a.bat", "a.lnk", "a.js", "a.html", "a.docm", "a.xlsm", "a.msi", "a.ps1", "a.iso", "a.url", "a")) assertFalse(name, Opener.isDocument(name))
    }

    @Test fun `only KU Leuven's pages open in the app`() {
        for (url in listOf(Toledo.LOGIN, KuLoket.EXAMS, "https://www.kuleuven.be/kuloket", "${Archive.PLAYER}1_example")) assertTrue(url, opensInApp(url))
        for (url in listOf("http://www.kuleuven.be", "https://kuleuven.be.example.org", "https://notkuleuven.be", "file:///C:/a", "javascript:alert(1)", "https://example.org/#kuleuven.be", "https://cdnapisec.kaltura.com/p/1/embedPlaykitJs/uiconf_id/1?entry_id=1_example")) assertFalse(url, opensInApp(url))
        assertTrue(loginFinished(Toledo.LOGIN, "https://ultra.edu.kuleuven.cloud/ultra/course"))
        assertFalse(loginFinished(Toledo.LOGIN, "https://idp.kuleuven.be/idp/?back=https://ultra.edu.kuleuven.cloud/ultra"))
    }

    @Test fun `an app from the Store uses the folder that other programs can read`() {
        val name = Disk.storeName("C:\\Program Files\\WindowsApps\\Example.StudyApp_1.2.5.0_x64__abcdefgh12345\\app.exe")
        assertEquals("Example.StudyApp_abcdefgh12345", name)
        assertEquals(java.io.File("/local/Packages/$name/LocalState/ToledoSolution"), Disk.folder(java.io.File("/local"), name))
        assertEquals(java.io.File("/local/ToledoSolution"), Disk.folder(java.io.File("/local"), Disk.storeName("C:\\Users\\x\\AppData\\Local\\app\\app.exe")))
    }
}
