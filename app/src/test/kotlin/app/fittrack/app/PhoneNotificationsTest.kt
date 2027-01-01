package app.fittrack.app

import android.app.Notification
import android.app.Person
import androidx.test.core.app.ApplicationProvider
import app.fittrack.app.plugins.PhoneNotifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a band or watch is told about the notifications of other apps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhoneNotificationsTest {
    private val context = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private fun builder() = Notification.Builder(context, "chat").setSmallIcon(android.R.drawable.ic_dialog_info)

    @Test fun `a plain notification gives its title and its longest text`() {
        val n = builder().setContentTitle("Ana").setContentText("Hola").setStyle(Notification.BigTextStyle().bigText("Hola, ¿vienes mañana?")).build()
        assertEquals("Ana" to "Hola, ¿vienes mañana?", PhoneNotifications.texts(n.extras))
        assertEquals("other", PhoneNotifications.kindOf(n))
    }

    @Test fun `a chat gives its newest message and who wrote it`() {
        val me = Person.Builder().setName("Me").build()
        val style = Notification.MessagingStyle(me).setConversationTitle("Family")
            .addMessage("First", 1, Person.Builder().setName("Luis").build())
            .addMessage("Last one", 2, Person.Builder().setName("Ana").build())
        val n = builder().setStyle(style).setCategory(Notification.CATEGORY_MESSAGE).build()
        assertEquals("Ana @ Family" to "Last one", PhoneNotifications.texts(n.extras))
        assertEquals("message", PhoneNotifications.kindOf(n))
    }

    @Test fun `the kind comes from what the app says`() {
        mapOf(
            Notification.CATEGORY_CALL to "call", Notification.CATEGORY_MISSED_CALL to "missedCall", Notification.CATEGORY_EMAIL to "email",
            Notification.CATEGORY_REMINDER to "event", Notification.CATEGORY_PROGRESS to "other",
        ).forEach { (category, kind) -> assertEquals(category, kind, PhoneNotifications.kindOf(builder().setCategory(category).build())) }
    }

    @Test fun `without the person's permission nothing is heard`() {
        assertFalse(PhoneNotifications.allowed(context))
        assertFalse(PhoneNotifications.listening.value)
    }
}
