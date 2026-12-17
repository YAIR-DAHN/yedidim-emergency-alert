package il.volunteer.alert

import android.app.Notification
import android.app.RemoteInput
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.service.notification.StatusBarNotification
import android.widget.Toast

/** Things a volunteer does with a call: navigate, copy the address. */
object CallActions {

    fun navigate(ctx: Context, query: String, waze: Boolean) {
        val uri = if (waze) Uri.parse("https://waze.com/ul?q=${Uri.encode(query)}&navigate=yes")
        else Uri.parse("geo:0,0?q=${Uri.encode(query)}")
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Toast.makeText(ctx, "לא נמצאה אפליקציית ניווט", Toast.LENGTH_LONG).show() }
    }

    fun copyAddress(ctx: Context, address: String) {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("כתובת", address))
        Toast.makeText(ctx, "הכתובת הועתקה", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Quick reply to the group ("בדרך") without opening WhatsApp. It uses the
 * reply action that WhatsApp itself puts on its notification, the same one
 * the "reply" box in the notification shade uses, so the message goes out
 * from the volunteer's own WhatsApp, only when they tap the button.
 */
object QuickReply {

    @Volatile private var action: Notification.Action? = null
    @Volatile private var chat: String? = null

    /** Remembers the reply action of [sbn] for the chat [chatTitle]. */
    fun capture(sbn: StatusBarNotification, chatTitle: String?) {
        val a = findReplyAction(sbn.notification) ?: return
        action = a
        chat = chatTitle
    }

    /** Keeps the action fresh when the same chat posts again. */
    fun refreshIfSameChat(sbn: StatusBarNotification, chatTitle: String?) {
        if (chatTitle != null && chatTitle == chat) capture(sbn, chatTitle)
    }

    fun availableFor(chatTitle: String?): Boolean = action != null && chatTitle != null && chatTitle == chat

    /** Sends [text] to the group. Returns false if WhatsApp did not take it. */
    fun send(ctx: Context, text: String): Boolean {
        val a = action ?: return false
        val inputs = a.remoteInputs ?: return false
        return runCatching {
            val intent = Intent()
            val results = Bundle()
            inputs.forEach { results.putCharSequence(it.resultKey, text) }
            RemoteInput.addResultsToIntent(inputs, intent, results)
            a.actionIntent.send(ctx, 0, intent)
            Log.i("quick reply sent to $chat")
        }.onFailure { Log.w("quick reply failed: $it") }.isSuccess
    }

    private fun findReplyAction(n: Notification): Notification.Action? {
        fun ok(a: Notification.Action?) = a?.actionIntent != null && a.remoteInputs?.any { it.allowFreeFormInput } == true
        n.actions?.firstOrNull { ok(it) }?.let { return it }
        return runCatching { Notification.WearableExtender(n).actions.firstOrNull { ok(it) } }.getOrNull()
    }
}
