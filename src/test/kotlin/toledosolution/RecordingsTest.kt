package toledosolution

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import toledosolution.data.Archive
import toledosolution.data.ContentItem
import toledosolution.data.ContentKind
import toledosolution.data.CopiedFile
import toledosolution.data.Disk
import toledosolution.data.Kept
import toledosolution.data.Opener
import toledosolution.data.Prefs
import toledosolution.data.Recordings
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class RecordingsTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val messages = LinkedBlockingQueue<String>()
    private val kept by lazy { Kept(folder.root.resolve("kept"), spare = 0) }
    private val recordings by lazy { Recordings(kept, folder.root.resolve("part"), CoroutineScope(Dispatchers.Default), Prefs(folder.root.resolve("places.json")), { videos }, server.url("/").toString().trimEnd('/')) }
    private var videos: java.io.File? = null
    private val urls = listOf("${Archive.PLAYER}1_first", "${Archive.PLAYER}1_second")

    private fun items(urls: List<String>, title: String = "Lecture") = urls.map { ContentItem(it, title, "", ContentKind.LINK, it) }

    @Before fun start() {
        Lang.use("en")
        server.start()
    }

    @After fun stop() = server.shutdown()

    private fun film(size: Int) = MockResponse().setHeader("Content-Type", "video/mp4").setBody(Buffer().write(ByteArray(size)))

    @Test fun `saves recordings one by one, and deletes them again`() = runBlocking {
        server.enqueue(film(300_000))
        // The second one has no sharp version.
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(film(1000))
        recordings.save("Course", items(urls + "https://example.org/other")) { messages += it }
        assertEquals("The recordings are on your computer", messages.poll(20, TimeUnit.SECONDS))
        assertEquals(urls.toSet(), recordings.state.value.saved)
        // Also while the setting for videos is off.
        assertEquals(listOf(300_000L, 1000L), urls.map { recordings.file(it)!!.length() })
        val asked = List(3) { server.takeRequest() }
        assertTrue(asked[0].path!!, "/entryId/1_first/" in asked[0].path!!)
        assertTrue(asked.all { it.getHeader("Cookie") == null })
        assertEquals(emptyList<Any>(), folder.root.resolve("part").listFiles()!!.toList())

        recordings.delete(urls[0])
        assertNull(recordings.file(urls[0]))
        recordings.clear()
        recordings.look("Course", items(urls))
        assertEquals(setOf(urls[1]), recordings.state.value.saved)
    }

    @Test fun `half a recording doesn't stay, and one that is too large neither`() {
        server.enqueue(film(500_000).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        recordings.save("Course", items(urls.take(1))) { messages += it }
        assertEquals("Couldn't save 1 recordings. Try those again later.", messages.poll(20, TimeUnit.SECONDS))
        assertNull(recordings.file(urls[0]))
        while (recordings.state.value.queue.isNotEmpty()) Thread.sleep(10)
        Thread.sleep(200)
        server.enqueue(film(10).setHeader("Content-Length", "26000000"))
        recordings.save("Course", items(urls)) { messages += it }
        assertTrue(messages.poll(20, TimeUnit.SECONDS)!!.startsWith("There's no more space"))
        assertEquals(emptySet<String>(), recordings.state.value.saved)
    }

    @Test fun `on the student's own computer, recordings have their own names in the Videos folder`() = runBlocking {
        // Saved by an older version, which hid it.
        server.enqueue(film(1000))
        recordings.save("Course", items(urls.take(1))) { messages += it }
        assertEquals("The recordings are on your computer", messages.poll(20, TimeUnit.SECONDS))
        while (recordings.state.value.queue.isNotEmpty()) Thread.sleep(10)
        val place = folder.root.resolve("Videos")
        videos = place
        recordings.look("Signals: part 1", items(urls, "Lecture 1/2.mp4"))
        val first = place.resolve("Signals_ part 1/Lecture 1_2.mp4")
        assertEquals(first, recordings.visible(urls[0]))
        assertEquals(1000L, first.length())
        assertNull(kept.file(urls[0]))

        // The same name, and it doesn't replace the first one.
        Thread.sleep(200)
        server.enqueue(film(2000))
        recordings.save("Signals: part 1", items(urls, "Lecture 1/2.mp4")) { messages += it }
        assertEquals("The recordings are in your Videos folder", messages.poll(20, TimeUnit.SECONDS))
        assertEquals(setOf("Lecture 1_2.mp4", "Lecture 1_2 (2).mp4"), first.parentFile.list()!!.toSet())
        assertEquals(2000L, recordings.file(urls[1])!!.length())

        // The student deleted one in File Explorer.
        first.delete()
        recordings.look("Signals: part 1", items(urls))
        assertEquals(setOf(urls[1]), recordings.state.value.saved)
        recordings.delete(urls[1])
        assertEquals(emptyList<String>(), place.list()!!.toList())
    }

    @Test fun `finds the Videos folder of this computer`() {
        assertTrue(Disk.videos.path, Disk.videos.isAbsolute && Disk.videos.name == "Videos")
        // On Windows, the answer has to come from Windows itself.
        if (Opener.windows) assertEquals(Disk.videos.path, com.sun.jna.platform.win32.Shell32Util.getKnownFolderPath(com.sun.jna.platform.win32.KnownFolders.FOLDERID_Videos))
    }

    @Test fun `a copied recording is a file on the clipboard`() {
        val file = folder.newFile("Lecture 1.mp4")
        val files = java.awt.datatransfer.DataFlavor.javaFileListFlavor
        assertEquals(listOf(file), CopiedFile(file).getTransferData(files))
        if (!Opener.windows) return
        assertTrue(Opener(folder.newFolder()).copy(file))
        assertEquals(listOf(file), java.awt.Toolkit.getDefaultToolkit().systemClipboard.getData(files))
    }
}
