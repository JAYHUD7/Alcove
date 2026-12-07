package app.alcove

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Android tells the new version of Alcove it has just replaced the old one (MY_PACKAGE_REPLACED). If you pressed Done
 * on the update screen, Alcove reopens straight away: as the home app it may start itself from the background, so the
 * reload is over before Android's own launcher gets a look in. After an update installed behind a game it does
 * nothing; the game stays in front.
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val prefs = ctx.getSharedPreferences("odin", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("reloadAfterUpdate", false)) return
        prefs.edit().remove("reloadAfterUpdate").apply()
        runCatching {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
    }
}
