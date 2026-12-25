package ro.latimp.app.remind

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ro.latimp.app.LatimpApp
import ro.latimp.app.LtWidget

/** Alarma memento-urilor, miezul nopții pentru widget și momentele în care Android o pierde sau o lasă la ora greșită: repornire, actualizare, ora sau fusul schimbat. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val restart = intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!restart && intent.action !in setOf(Scheduler.FIRE, LtWidget.MIDNIGHT, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) return
        LtWidget.update(ctx) // întâi din datele salvate: merge și cu agenda nepreluată sau imposibil de citit
        val core = (ctx.applicationContext as LatimpApp).core
        val result = goAsync()
        core.scope.launch {
            try {
                if (intent.action == LtWidget.MIDNIGHT) core.widget.write()
                else {
                    val ready = core.scheduler.fire()
                    core.widget.write() // acum, nu la 0,8 s: atunci procesul poate să nu mai existe
                    if (ready) withTimeoutOrNull(WAIT_MS) { core.push?.idle() } else if (restart) core.notifier.askToOpen()
                }
            } catch (e: Exception) { Log.w("ReminderReceiver", "failed", e) } finally { result.finish() }
        }
    }
}
