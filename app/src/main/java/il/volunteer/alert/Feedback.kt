package il.volunteer.alert

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast

/** Credit and feedback: who made the app and how to reach them. */
object Feedback {
    const val DEVELOPER = "YD Systems"
    private const val WHATSAPP = "972559550201"
    private const val EMAIL = "yairdahn@gmail.com"

    const val DISCLAIMER =
        "האפליקציה פותחה באופן עצמאי בידי $DEVELOPER, כדי לעזור למתנדבים לא לפספס קריאות. " +
            "היא אינה אפליקציה רשמית של ארגון ידידים, ואינה מטעם הארגון או באחריותו. " +
            "ההנחיות של ידידים ושל המוקד קודמות לכל מה שמופיע בה, והיא אינה תחליף למעקב אחרי הקבוצה."

    const val SHORT_DISCLAIMER = "פותחה באופן עצמאי בידי $DEVELOPER. זו אינה אפליקציה רשמית של ארגון ידידים."

    private fun intro(ctx: Context) =
        "משוב על התראת חירום (גרסה ${Updater.installedVersionName(ctx)}, ${Build.MANUFACTURER} ${Build.MODEL}, אנדרואיד ${Build.VERSION.RELEASE}):\n\n"

    fun whatsapp(ctx: Context) = open(ctx,
        Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$WHATSAPP?text=" + Uri.encode(intro(ctx)))))

    fun email(ctx: Context) = open(ctx,
        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$EMAIL"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(EMAIL))
            .putExtra(Intent.EXTRA_SUBJECT, "משוב על התראת חירום")
            .putExtra(Intent.EXTRA_TEXT, intro(ctx)))

    private fun open(ctx: Context, i: Intent) {
        runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Toast.makeText(ctx, "לא נמצאה אפליקציה מתאימה בטלפון", Toast.LENGTH_LONG).show() }
    }
}
