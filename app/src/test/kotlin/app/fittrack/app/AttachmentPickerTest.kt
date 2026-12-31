package app.fittrack.app

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fittrack.plugin.AiAttachment
import app.fittrack.plugin.tr
import app.fittrack.ui.AttachmentException
import app.fittrack.ui.AttachmentLoader
import app.fittrack.ui.AttachmentPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/** "Attach photo or file": the menu, the list, the intents it starts and what is read from picked files. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class AttachmentPickerTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private var files by mutableStateOf<List<AiAttachment>>(emptyList())

    private fun show(camera: Boolean = true) {
        shadowOf(compose.activity.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, camera)
        compose.runOnUiThread { compose.activity.setContent { AttachmentPicker(files, { files = it }) } }
    }

    private fun openMenu() = compose.onNodeWithText(tr("Attach photo or file")).performClick()

    private fun file(name: String, bytes: ByteArray): Uri = Uri.parse("content://files/$name").also {
        shadowOf(compose.activity.contentResolver).registerInputStream(it, bytes.inputStream())
    }

    private fun png(w: Int, h: Int) = ByteArrayOutputStream().also {
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    @Test fun menuAsksWhatToAttach() {
        show()
        openMenu()
        listOf("Take a photo", "Choose photos", "Choose a file").forEach { compose.onNodeWithText(tr(it)).assertIsDisplayed() }
    }

    @Test fun noCameraNoPhotoOption() {
        show(camera = false)
        openMenu()
        compose.onNodeWithText(tr("Choose photos")).assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText(tr("Take a photo")).fetchSemanticsNodes().size)
    }

    @Test fun takingAPhotoHandsTheCameraAPlaceToWrite() {
        show()
        openMenu()
        compose.onNodeWithText(tr("Take a photo")).performClick()
        compose.waitForIdle()
        val started = generateSequence { shadowOf(compose.activity).nextStartedActivityForResult }.map { it.intent }
            .first { it.action == android.provider.MediaStore.ACTION_IMAGE_CAPTURE }
        @Suppress("DEPRECATION") val out = started.getParcelableExtra<Uri>(android.provider.MediaStore.EXTRA_OUTPUT)!!
        assertEquals(compose.activity.packageName + ".files", out.authority)
        // The camera app writes there and reports success: the photo joins the list.
        val taken = java.io.File(compose.activity.cacheDir, "attachments").listFiles()!!.let { list ->
            java.io.File(compose.activity.cacheDir, "attachments/" + out.lastPathSegment).also { assertTrue(list.isEmpty()) }
        }
        taken.writeBytes(png(400, 300))
        compose.runOnUiThread { shadowOf(compose.activity).receiveResult(started, android.app.Activity.RESULT_OK, null) }
        compose.waitUntil(10_000) { files.isNotEmpty() }
        assertEquals(AiAttachment.Kind.IMAGE, files.single().kind)
        compose.waitUntil(5_000) { !taken.exists() }
    }

    @Test fun removingAFile() {
        files = listOf(AiAttachment.text("a.csv", "x"), AiAttachment.pdf("b.pdf", ByteArray(1), 3))
        show()
        compose.onNodeWithText(tr("{0} pages", 3)).assertIsDisplayed()
        compose.onNodeWithContentDescription(tr("Remove {0}", "a.csv")).performClick()
        compose.waitForIdle()
        assertEquals(listOf("b.pdf"), files.map { it.name })
    }

    @Test fun picturesAreScaledDownToJpeg() {
        // A file manager that does not say it is a picture.
        val a = AttachmentLoader.load(compose.activity, file("label.png", png(3136, 1568)))
        assertEquals(AiAttachment.Kind.IMAGE, a.kind)
        assertEquals("label.png", a.name)
        assertEquals(1568 to 784, a.width to a.height)
        val sent = BitmapFactory.decodeByteArray(a.bytes, 0, a.bytes.size)
        assertEquals(1568 to 784, sent.width to sent.height)
        assertEquals(0xFF.toByte() to 0xD8.toByte(), a.bytes[0] to a.bytes[1])
    }

    @Test fun textFilesAreReadAndOthersRefused() {
        val gpx = AttachmentLoader.load(compose.activity, file("ride.gpx", "<gpx/>".toByteArray()))
        assertEquals(AiAttachment.Kind.TEXT, gpx.kind)
        assertEquals("<gpx/>", gpx.text)
        refused(file("plan.docx", byteArrayOf(0x50, 0x4B, 3, 4, 0, 0, 1)), "plan.docx")
        refused(file("empty.txt", ByteArray(0)), "empty.txt")
        refused(file("long.txt", ByteArray(AiAttachment.MAX_TEXT_CHARS + 1) { 'a'.code.toByte() }), "long.txt")
    }

    private fun refused(uri: Uri, name: String) {
        try {
            AttachmentLoader.load(compose.activity, uri)
            fail("$name should be refused")
        } catch (e: AttachmentException) {
            assertTrue(e.message, e.message!!.contains(name))
        }
    }
}
