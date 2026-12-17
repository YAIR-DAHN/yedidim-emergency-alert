package il.volunteer.alert

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import android.os.Process
import android.service.notification.StatusBarNotification
import android.widget.Button
import android.widget.TextView
import android.view.View
import android.view.ViewGroup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Runs the real app code on a simulated Android 14 (Robolectric):
 * WhatsApp-style notifications in, alarm / notification / restore out.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppTest {

    private lateinit var ctx: Context
    private lateinit var listener: WhatsAppListener
    private val group = "ידידים - חירום דן"
    private var nextId = 1

    @Before
    fun setUp() {
        Store.resetForTests()
        ctx = RuntimeEnvironment.getApplication()
        listener = Robolectric.setupService(WhatsAppListener::class.java)
    }

    @After
    fun tearDown() {
        AlarmController.stop(ctx)
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun nm() = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private fun am() = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** Builds a notification the way WhatsApp does: MessagingStyle with a group title. */
    private fun whatsApp(text: String, chat: String = group, sender: String = "שלמה", isGroup: Boolean = true, pkg: String = "com.whatsapp"): StatusBarNotification {
        val styleCls = Class.forName("android.app.Notification\$MessagingStyle")
        val style = styleCls.getConstructor(CharSequence::class.java).newInstance("אני")
        styleCls.getMethod("setConversationTitle", CharSequence::class.java).invoke(style, chat)
        styleCls.getMethod("setGroupConversation", Boolean::class.javaPrimitiveType).invoke(style, isGroup)
        styleCls.getMethod("addMessage", CharSequence::class.java, Long::class.javaPrimitiveType, CharSequence::class.java)
            .invoke(style, text, System.currentTimeMillis(), sender)
        @Suppress("DEPRECATION")
        val b = Notification.Builder(ctx).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(chat).setContentText(text)
        b.setStyle(style as Notification.Style)
        Compat.setChannel(b, "whatsapp")
        val n = b.build()
        val cls = StatusBarNotification::class.java
        val ctor = cls.constructors.first { it.parameterTypes.size == 10 && it.parameterTypes[6] == Notification::class.java }
        return ctor.newInstance(pkg, pkg, nextId++, "t", 10001, 0, n, Process.myUserHandle(), null, System.currentTimeMillis()) as StatusBarNotification
    }

    private fun postedTitles(): List<String> =
        shadowOf(nm()).allNotifications.mapNotNull { it.extras.getCharSequence("android.title")?.toString() }

    @Test
    fun extractorReadsWhatsAppMessagingStyle() {
        val msgs = MessageExtractor.extract(whatsApp("🚨מוקד חירום דן🚨\nבני ברק הרצל 12\nילד נעול ברכב"))
        assertEquals(1, msgs.size)
        val m = msgs[0]
        assertEquals(group, m.conversationTitle)
        assertEquals("שלמה", m.sender)
        assertTrue(m.isGroup)
        assertFalse(m.isFromSelf)
        assertTrue(m.text.startsWith("🚨מוקד חירום דן"))
    }

    @Test
    fun dispatchCallRingsThroughDoNotDisturbAndRestores() {
        shadowOf(nm()).setNotificationPolicyAccessGranted(true)
        nm().setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        am().setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)

        listener.handle(whatsApp("🚨מוקד חירום דן🚨\nבני ברק הרצל 12\nילד נעול ברכב ח.ח.א"))
        idle()

        assertTrue("alarm should ring", AlarmController.ringing)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALARMS, nm().currentInterruptionFilter)
        assertEquals(am().getStreamMaxVolume(AudioManager.STREAM_ALARM), am().getStreamVolume(AudioManager.STREAM_ALARM))
        assertTrue(postedTitles().any { it.contains("מוקד חירום דן") })
        assertNotNull(Store.get(ctx).restoreState())

        AlarmController.stop(ctx)
        idle()
        assertFalse(AlarmController.ringing)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_NONE, nm().currentInterruptionFilter)
        assertEquals(2, am().getStreamVolume(AudioManager.STREAM_ALARM))
        assertNull(Store.get(ctx).restoreState())
    }

    @Test
    fun chatterStaysQuiet() {
        for (t in listOf("בדרך", "מקום דקה", "חולצה עצמאית", "דלת מגנט טרוקה\nמי נותן זמנים לחילוץ ?")) {
            listener.handle(whatsApp(t))
        }
        idle()
        assertFalse(AlarmController.ringing)
        assertTrue(postedTitles().isEmpty())
        assertEquals(4, Store.get(ctx).logEntries().size)
    }

    @Test
    fun privateChatWithKeywordDoesNotRing() {
        listener.handle(whatsApp("🚨מוקד חירום דן🚨\nבדיקה", chat = "דני", isGroup = false))
        idle()
        assertFalse(AlarmController.ringing)
        assertTrue(postedTitles().isEmpty())
    }

    @Test
    fun otherAppsAreIgnored() {
        listener.handle(whatsApp("🚨מוקד חירום דן🚨\nבני ברק הרצל 12\nילד", pkg = "org.telegram.messenger"))
        idle()
        assertFalse(AlarmController.ringing)
        assertTrue(Store.get(ctx).logEntries().isEmpty())
    }

    @Test
    fun recallGetsNormalNotificationOnly() {
        listener.handle(whatsApp("🚨🚨\nאלופים מי יוצא?\nתינוקת נעולה בתוך החדר"))
        idle()
        assertFalse(AlarmController.ringing)
        assertEquals(1, postedTitles().size)
    }

    @Test
    fun repostedNotificationDoesNotRingTwice() {
        val sbn = whatsApp("🚨מוקד חירום דן🚨\nבני ברק הרצל 12\nילד נעול ברכב")
        listener.handle(sbn)
        idle()
        assertTrue(AlarmController.ringing)
        AlarmController.stop(ctx); idle()
        listener.handle(sbn) // WhatsApp re-posts / updates the same notification
        idle()
        assertFalse(AlarmController.ringing)
    }

    @Test
    fun businessAppWorksToo() {
        listener.handle(whatsApp("🚨מוקד חירום מרכז🚨\nרמת גן ביאליק 7\nלכודים במעלית", pkg = "com.whatsapp.w4b"))
        idle()
        assertTrue(AlarmController.ringing)
    }

    @Test
    fun alertScreenShowsDetails() {
        listener.handle(whatsApp("🚨מוקד חירום דן🚨\nבני ברק הרצל 12\nילד נעול ברכב"))
        idle()
        val a = Robolectric.buildActivity(AlertActivity::class.java).setup().get()
        val texts = allTexts(a.window.decorView)
        assertTrue(texts.toString(), texts.any { it.contains("ילד נעול ברכב") })
        assertTrue(texts.any { it.contains("בני ברק הרצל 12") })
        val mute = allViews(a.window.decorView).filterIsInstance<Button>().first { it.text.contains("השתק") }
        mute.performClick()
        idle()
        assertFalse(AlarmController.ringing)
    }

    @Test
    fun settingsScreenOpensAndSaves() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val save = allViews(a.window.decorView).filterIsInstance<Button>().first { it.text.contains("שמור") }
        save.performClick()
        idle()
        assertEquals(group.substringBefore(" דן"), Store.get(ctx).config().profiles.first().groupNames.first())
        val test = allViews(a.window.decorView).filterIsInstance<Button>().first { it.text.contains("התראת ניסיון") }
        test.performClick()
        idle()
        assertTrue(AlarmController.ringing)
    }

    private fun allViews(v: View): List<View> =
        listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { allViews(v.getChildAt(it)) } else emptyList()

    private fun allTexts(v: View) = allViews(v).filterIsInstance<TextView>().map { it.text.toString() }
}
