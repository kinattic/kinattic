package app.fittrack.app

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which files other apps can open with KinAttic, by the way each app describes them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OpenFileFilterTest {
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()

    private fun offered(uri: String, type: String): Boolean =
        app.packageManager.queryIntentActivities(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), type), 0)
            .any { it.activityInfo.packageName == app.packageName }

    @Test fun `My Files gives an empty type and a link without the name`() {
        assertEquals(true, offered("content://media/external/file/1000088", ""))
        assertEquals(true, offered("content://0@media/external/file/1000088", ""))
        assertEquals(true, offered("content://media/external_primary/file/1000088", ""))
        assertEquals(true, offered("content://com.sec.android.app.myfiles.FileProvider/device_storage/1000088", ""))
    }

    @Test fun `other apps give a general type or the name`() {
        assertEquals(true, offered("content://com.whatsapp.provider.media/item/42", "application/octet-stream"))
        for (name in listOf("Back, biceps and core", "Zwift Click v2 (3)", "soccer")) {
            assertEquals(name, true, offered("content://some.files/Download/" + Uri.encode("$name.fittrack"), ""))
        }
    }

    @Test fun `photos and documents of other apps are left alone`() {
        assertEquals(false, offered("content://media/external/images/media/12", "image/jpeg"))
        assertEquals(false, offered("content://com.whatsapp.provider.media/item/42", "application/pdf"))
        assertEquals(false, offered("content://com.whatsapp.provider.media/item/42", "image/jpeg"))
    }
}
