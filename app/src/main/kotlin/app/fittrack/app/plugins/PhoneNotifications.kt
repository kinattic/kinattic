package app.fittrack.app.plugins

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import app.fittrack.pluginkit.PhoneNotification
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The notifications of other apps, for bands and watches that show them (plugin API 15). Android runs this service
 * once the person gave KinAttic notification access. Nothing is kept: each notification goes to the watches that want
 * it, through [events], and is forgotten.
 */
class PhoneNotifications : NotificationListenerService() {
    override fun onListenerConnected() { bound.value = true }

    override fun onListenerDisconnected() { bound.value = false }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try { posted(sbn) } catch (_: Exception) { /* One odd notification must not stop the others. */ }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) { gone(sbn.key) }

    private fun posted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        val call = isCall(n, sbn.isOngoing, sbn.packageName in callApps(), sbn.packageName)
        // A call that was answered goes on as a call with a running clock: the watch stops ringing.
        if (call && ongoingCall(n)) { gone(sbn.key); skipped(sbn, "answered or ongoing"); return }
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) { if (call) skipped(sbn, "group summary"); return }
        if (!call && (sbn.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0)) return
        // What the person made silent on the phone stays silent on the wrist; a ringing call always counts.
        val ranking = Ranking()
        if (!call && currentRanking?.getRanking(sbn.key, ranking) == true && ranking.importance in 1 until NotificationManager.IMPORTANCE_DEFAULT) return
        val (title, text) = texts(n.extras ?: Bundle.EMPTY)
        if (title.isBlank() && text.isBlank() && !call) return
        val shown = PhoneNotification(idOf(sbn.key), sbn.packageName, label(sbn.packageName), title, text, if (call) "call" else kindOf(n), sbn.postTime / 1000)
        // Apps post the same one again for nothing (a new time, a progress bar): only a change counts.
        synchronized(said) {
            val what = listOf(title, text, shown.kind).hashCode()
            if (said[sbn.key] == what) return
            said[sbn.key] = what
            if (said.size > KEEP) said.remove(said.keys.first())
        }
        _events.tryEmit(Event.Shown(shown))
    }

    /** The phone's own call apps: the dialer the person chose and the one the phone came with. */
    private fun callApps(): Set<String> = try {
        getSystemService(TelecomManager::class.java)?.let { setOfNotNull(it.defaultDialerPackage, it.systemDialerPackage) }.orEmpty()
    } catch (_: Exception) { emptySet() }

    /** Only which app and why, never what it says, for the watch's connection log. */
    private fun skipped(sbn: StatusBarNotification, why: String) { _events.tryEmit(Event.Skipped(sbn.packageName, why)) }

    private fun label(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }

    sealed interface Event {
        data class Shown(val notification: PhoneNotification) : Event
        data class Gone(val id: Int) : Event
        /** A call it heard and did not pass on. */
        data class Skipped(val app: String, val why: String) : Event
    }

    companion object {
        /** How many notifications are told apart at once; older ones get a new number if they come back. */
        private const val KEEP = 300

        private val bound = MutableStateFlow(false)
        /** True while Android lets this service hear notifications. */
        val listening: StateFlow<Boolean> = bound.asStateFlow()

        private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        val events: SharedFlow<Event> = _events.asSharedFlow()

        private val ids = LinkedHashMap<String, Int>()
        private val said = LinkedHashMap<String, Int>()
        private var next = 0

        private fun idOf(key: String): Int = synchronized(ids) {
            ids[key] ?: run {
                next = if (next >= Int.MAX_VALUE - 1) 1 else next + 1
                ids[key] = next
                if (ids.size > KEEP) ids.remove(ids.keys.first())
                next
            }
        }

        private fun gone(key: String) {
            synchronized(said) { said.remove(key) }
            val id = synchronized(ids) { ids.remove(key) } ?: return
            _events.tryEmit(Event.Gone(id))
        }

        /** Whether the person gave KinAttic notification access in Android's settings. */
        fun allowed(context: Context): Boolean {
            val me = ComponentName(context, PhoneNotifications::class.java)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) context.getSystemService(NotificationManager::class.java)?.isNotificationListenerAccessGranted(me) == true
            else Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** Android's page where the person gives notification access, at KinAttic itself where the phone can. */
        fun settings(context: Context): Intent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(context, PhoneNotifications::class.java).flattenToString())
            else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

        /** Android 12 marks a call notification as incoming (1), ongoing (2) or being screened (3). */
        private const val EXTRA_CALL_TYPE = "android.callType"
        private const val CALL_ONGOING = 2

        private const val CALL_STYLE = "android.app.Notification\$CallStyle"

        /**
         * A ringing or running call: its category, Android's call template, or (as some phones' own call screens post
         * it, without a category) an ongoing notification of a call app, or of any app whose package is a call screen,
         * that opens a full screen.
         */
        internal fun isCall(n: Notification, ongoing: Boolean, fromCallApp: Boolean, pkg: String = ""): Boolean =
            n.category == Notification.CATEGORY_CALL ||
                n.extras?.getString(Notification.EXTRA_TEMPLATE) == CALL_STYLE ||
                (ongoing && n.fullScreenIntent != null && (fromCallApp || CALL_SCREEN.containsMatchIn(pkg)))

        private val CALL_SCREEN = Regex("incallui|telecom|dialer", RegexOption.IGNORE_CASE)

        /** Answered: Android 12's call type says so, or a running clock on a call that no longer opens a full screen. */
        internal fun ongoingCall(n: Notification): Boolean = n.extras?.getInt(EXTRA_CALL_TYPE, 0).let { type ->
            type == CALL_ONGOING || (type == 0 && n.fullScreenIntent == null && n.extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) == true)
        }

        /** What the app says it is about: see [PhoneNotification.KINDS]. */
        internal fun kindOf(n: Notification): String = when (n.category) {
            Notification.CATEGORY_CALL -> "call"
            Notification.CATEGORY_MISSED_CALL -> "missedCall"
            Notification.CATEGORY_MESSAGE -> "message"
            Notification.CATEGORY_EMAIL -> "email"
            Notification.CATEGORY_EVENT, Notification.CATEGORY_REMINDER, Notification.CATEGORY_ALARM -> "event"
            else -> if (n.extras?.containsKey(Notification.EXTRA_MESSAGES) == true) "message" else "other"
        }

        /** The title (often who wrote) and the text: for a chat the newest message and its sender. */
        internal fun texts(extras: Bundle): Pair<String, String> {
            var title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            var text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
            @Suppress("DEPRECATION")
            val last = extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.lastOrNull() as? Bundle
            if (last != null) {
                last.getCharSequence("text")?.toString()?.takeIf { it.isNotBlank() }?.let { text = it }
                val sender = last.getCharSequence("sender")?.toString()
                val conversation = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
                if (!sender.isNullOrBlank()) title = if (!conversation.isNullOrBlank() && conversation != sender) "$sender @ $conversation" else sender
            }
            return title.trim() to text.trim()
        }
    }
}
