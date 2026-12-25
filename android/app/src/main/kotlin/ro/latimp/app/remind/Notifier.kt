package ro.latimp.app.remind

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import java.time.Instant
import java.util.Locale
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.MainActivity
import ro.latimp.app.R
import ro.latimp.app.agenda.truthy
import ro.latimp.core.Reminders
import ro.latimp.core.Reminders.Reminder

enum class PushState { On, Off, Denied }

/** Resursele în limba aplicației, în afara ecranului (notificări, widget). */
internal fun localized(ctx: Context, en: Boolean): Context = ctx.createConfigurationContext(Configuration(ctx.resources.configuration).apply { setLocale(Locale.forLanguageTag(if (en) "en" else "ro")) })

/** Notificările de pe acest telefon (q9n): dacă sunt pornite, dacă au voie să apară și cum arată. Nu cere niciodată permisiunea: o cere ecranul ([rememberPhoneSwitch]). */
class Notifier(private val ctx: Context, private val agenda: () -> JsonObject) {
    private val manager get() = ctx.getSystemService(NotificationManager::class.java)
    private val prefs by lazy { ctx.getSharedPreferences("remind", Context.MODE_PRIVATE) }

    /** `latimp.ln`: pornite pe acest telefon. După schimbare se cheamă [Scheduler.refresh]. */
    var here: Boolean
        get() = prefs.getBoolean(HERE, false)
        set(v) = prefs.edit { putBoolean(HERE, v); putBoolean(CHOSEN, true) }

    /** Întrebat ([PrimeSheet]) sau ales de utilizator pe acest telefon: conectarea nu mai întreabă. */
    var chosen: Boolean
        get() = prefs.getBoolean(CHOSEN, false)
        set(v) = prefs.edit { putBoolean(CHOSEN, v) }

    /** Alegerea din aplicația veche, o singură dată; dacă nu se poate citi acum, se încearcă la pornirea următoare. */
    fun takeOver(old: () -> Boolean) { if (!prefs.contains(HERE)) runCatching(old).onSuccess { prefs.edit { putBoolean(HERE, it) } } }

    /** `lnOn()&&S.nt.push`: utilizatorul le vrea aici, indiferent de permisiune. */
    val wanted: Boolean get() = here && push
    private val push get() = truthy((agenda()["nt"] as? JsonObject)?.get("push"))

    /** După conectare: contul vrea memento-uri, dar pe acest telefon nu sunt pornite și nimeni nu a fost întrebat. */
    val unasked: Boolean get() = push && !here && !chosen

    /** Android le lasă să apară: permisiunea (Android 13+), comutatorul aplicației și canalul. */
    val allowed: Boolean get() = manager.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 26 || manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)

    /** Permisiunea de la Android 13; înainte de el nu există. */
    val granted: Boolean get() = Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** `pushState`; [PushState.Denied] = pornite, dar blocate din setările telefonului. */
    fun state(): PushState = if (!wanted) PushState.Off else if (allowed) PushState.On else PushState.Denied

    val english get() = Reminders.english(agenda())

    /** Resursele în limba aplicației (`S.lang`), care poate diferi de a telefonului. */
    fun texts(): Context = localized(ctx, english)

    /** Cu eticheta și numărul 0, ca FCM: același memento venit și de la server se înlocuiește, nu apare de două ori. */
    fun show(r: Reminder) = post(0, texts(), r.title, r.body, Reminders.itemId(r.tag), r.at, r.tag)

    /** „Trimite o notificare de test”: cea dinainte dispare întâi, altfel a doua ar veni fără sunet. */
    fun test() { manager.cancel(TEST_ID); texts().let { post(TEST_ID, it, it.getString(R.string.ntf_test_title), it.getString(R.string.ntf_test_body), null, null) } }

    /** După actualizarea de la aplicația veche, cât timp preluarea așteaptă un ecran: cerem o dată deschiderea, fiindcă până atunci vin doar memento-urile programate deja ([oldReminders]). Limba e a telefonului, cea aleasă nu se știe încă. */
    fun askToOpen() {
        if (prefs.getBoolean(ASKED, false) || !allowed || oldReminders().isEmpty()) return
        post(ASK_ID, ctx, ctx.getString(R.string.upd_title), ctx.getString(R.string.upd_body), null, null)
        prefs.edit { putBoolean(ASKED, true) }
    }

    /** Preluarea s-a făcut: cererea de deschidere dispare, iar canalul apare în setările telefonului. */
    fun ready() { manager.cancel(ASK_ID); channel(texts()) }

    /** Ce avea programat pluginul LocalNotifications 7.0.7, în ordinea orei: `NOTIFICATION_STORE`, id -> JSON-ul notificării, șters când sună sau se anulează. Doar citit; o intrare stricată se sare. */
    fun oldReminders(): List<Reminder> = runCatching { ctx.getSharedPreferences("NOTIFICATION_STORE", Context.MODE_PRIVATE).all }.getOrDefault(emptyMap<String, Any>()).mapNotNull { (id, v) ->
        runCatching {
            val n = Json.parseToJsonElement(v as String) as JsonObject
            fun text(o: JsonElement?, k: String) = ((o as? JsonObject)?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.content
            Reminder(Instant.parse(text(n["schedule"], "at")!!), text(n, "title") ?: "LaTimp", text(n, "body").orEmpty(), text(n["extra"], "tag") ?: "old-$id")
        }.getOrNull()
    }.sortedBy { it.at }

    /** Etichetele din [oldReminders] arătate deja de noi. */
    val oldShown: Set<String> get() = prefs.getStringSet(OLD_SHOWN, null).orEmpty()
    fun showOld(r: Reminder) { show(r); prefs.edit { putStringSet(OLD_SHOWN, oldShown + r.tag) } }

    /** Canalele aplicației vechi (cel al alarmelor și cel al mesajelor de la server) dispar; dacă erau oprite sau pe silențios, rămâne așa și aici. */
    fun channel(c: Context = texts()) {
        if (Build.VERSION.SDK_INT < 26) return
        val old = listOfNotNull(manager.getNotificationChannel("default"), manager.getNotificationChannel("fcm_fallback_notification_channel"))
        manager.createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.rem_channel), old.minOfOrNull { it.importance } ?: NotificationManager.IMPORTANCE_DEFAULT))
        old.forEach { manager.deleteNotificationChannel(it.id) }
    }

    private fun post(id: Int, c: Context, title: String, body: String, item: String?, at: Instant?, tag: String? = null) {
        channel(c)
        val open = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (item != null) open.putExtra(ITEM, item)
        val n: Notification = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif).setColor(0xFF1C7752.toInt())
            .setContentTitle(title).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(id != ASK_ID).setOnlyAlertOnce(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setShowWhen(true).setWhen((at ?: Instant.now()).toEpochMilli())
            .setContentIntent(PendingIntent.getActivity(ctx, if (tag != null) idOf(tag) else id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
        manager.notify(tag, id, n)
    }

    companion object {
        /** Extra din intentul notificării: id-ul termenului de deschis. */
        const val ITEM = "item"
        const val CHANNEL = "reminders"
        internal const val ASK_ID = -2
        private const val TEST_ID = -1
        private const val HERE = "ln"
        private const val CHOSEN = "chosen"
        private const val ASKED = "asked"
        private const val OLD_SHOWN = "oldShown"

        /** `nid` (q9n): `hashCode` e aceeași sumă ca acolo. */
        internal fun idOf(tag: String): Int = (abs(tag.hashCode().toLong()) % 2_000_000_000 + 1).toInt()
    }
}
