package dz.sarlmanager

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*

data class Obligation(val id: String, val title: String, val category: String, val due: Calendar, val detail: String)

object Store {
    const val PREF = "sarl_manager"
    fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun done(c: Context, id: String) = prefs(c).getBoolean("done_$id", false)
    fun setDone(c: Context, id: String, value: Boolean) = prefs(c).edit().putBoolean("done_$id", value).apply()
    fun reminders(c: Context) = prefs(c).getBoolean("reminders", true)
    fun setReminders(c: Context, value: Boolean) = prefs(c).edit().putBoolean("reminders", value).apply()
}

class MainActivity : Activity() {
    private val navy = Color.rgb(16,36,62)
    private val teal = Color.rgb(18,184,166)
    private val pale = Color.rgb(242,246,250)
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private var filter = "Toutes"
    private val obligations by lazy { buildCalendar() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermission()
        createChannel()
        if (Store.reminders(this)) ReminderScheduler.scheduleAll(this, obligations)
        render()
    }

    private fun buildCalendar(): List<Obligation> {
        val y = Calendar.getInstance().get(Calendar.YEAR).let { if (it < 2027) 2027 else it }
        fun date(month: Int, day: Int): Calendar = Calendar.getInstance().apply {
            set(Calendar.YEAR, y); set(Calendar.MONTH, month); set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val result = mutableListOf<Obligation>()
        // Dates are planning reminders; confirm the applicable deadline with the tax office / social fund.
        result += Obligation("das", "DAS annuelle CNAS", "CNAS", date(0,30), "Déclaration annuelle nominative des salaires et salariés. Délai à confirmer auprès de la CNAS.")
        result += Obligation("casnos_assiette", "Déclaration annuelle d'assiette", "CASNOS", date(2,1), "Déclaration d'assiette du travailleur non salarié concerné.")
        result += Obligation("g4", "G4 + liasse fiscale / IBS", "DGI", date(3,30), "Déclaration annuelle des résultats et états fiscaux. Vérifier la date légale applicable.")
        result += Obligation("g29", "G29 — état annuel des salaires", "DGI", date(3,30), "État annuel des traitements et salaires si la société est concernée.")
        result += Obligation("ibs", "Solde de liquidation IBS", "DGI", date(4,20), "Solde IBS après imputation des acomptes, si dû.")
        result += Obligation("casnos_pay", "Cotisation annuelle CASNOS", "CASNOS", date(5,30), "Échéance indicative à confirmer sur l'avis CASNOS.")
        result += Obligation("ago", "Assemblée générale ordinaire annuelle", "Juridique", date(5,30), "Statuer sur les comptes annuels de l'exercice précédent.")
        result += Obligation("cnrc", "Dépôt des comptes sociaux au CNRC", "CNRC / BOAL", date(6,30), "Dépôt après approbation des comptes ; date réelle calculée à partir de la date de l'AG.")
        for (m in 0..11) {
            val dueMonth = (m + 1) % 12
            val dueYear = y + if (m == 11) 1 else 0
            val d = Calendar.getInstance().apply {
                set(Calendar.YEAR, dueYear); set(Calendar.MONTH, dueMonth); set(Calendar.DAY_OF_MONTH, 20)
                set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            result += Obligation("g50_$m", "G50 — déclaration mensuelle", "DGI", d, "TVA, IRG/retenues et autres rubriques selon la situation de la SARL.")
        }
        return result.sortedBy { it.due.timeInMillis }
    }

    private fun render() {
        val scroll = ScrollView(this).apply { setBackgroundColor(pale) }
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(22,20,22,28) }
        scroll.addView(page)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(22,22,22,22); setBackgroundColor(navy)
        }
        header.addView(text("SARL MANAGER DZ", 13, teal, true))
        header.addView(text("Bonjour, votre société\nreste sous contrôle.", 25, Color.WHITE, true).apply { setPadding(0,12,0,8) })
        header.addView(text("Assistant fiscal • social • juridique", 13, Color.LTGRAY, false))
        page.addView(header, match())
        val total = obligations.count { !Store.done(this, it.id) }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(18,16,18,16); setBackgroundColor(Color.WHITE)
        }
        panel.addView(text("VOTRE TABLEAU DE BORD", 11, Color.GRAY, true))
        panel.addView(text("$total obligations à suivre", 22, navy, true).apply { setPadding(0,7,0,2) })
        panel.addView(text("Les rappels sont programmés sur cet appareil.", 12, Color.DKGRAY, false))
        page.addView(panel, margin(match(), 14, 14, 0, 0))
        val reminderButton = Button(this).apply {
            text = if (Store.reminders(this@MainActivity)) "🔔  Rappels activés — gérer" else "🔕  Activer les rappels"
            setOnClickListener {
                Store.setReminders(this@MainActivity, !Store.reminders(this@MainActivity))
                if (Store.reminders(this@MainActivity)) ReminderScheduler.scheduleAll(this@MainActivity, obligations)
                else ReminderScheduler.cancelAll(this@MainActivity, obligations)
                render()
            }
        }
        page.addView(reminderButton, margin(match(), 10, 0, 0, 0))
        page.addView(text("ÉCHÉANCES", 13, navy, true).apply { setPadding(2,22,0,8) })
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Toutes","DGI","CNAS","CASNOS","Juridique","CNRC / BOAL").forEach { f ->
            val b = Button(this).apply {
                text = f; textSize = 10f; isAllCaps = false
                setOnClickListener { filter = f; render() }
            }
            tabs.addView(b, LinearLayout.LayoutParams(0, dp(42), 1f))
        }
        page.addView(tabs)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val visible = obligations.filter { filter == "Toutes" || it.category == filter }
        visible.forEach { ob -> list.addView(obligationCard(ob), margin(match(), 8, 8, 0, 0)) }
        page.addView(list)
        page.addView(text("Important : les dates préremplies sont des rappels de planification. Vérifiez les délais officiels selon votre régime, activité, effectif et situation juridique.", 12, Color.rgb(130,82,18), false).apply { setPadding(12,18,12,8) })
        setContentView(scroll)
    }

    private fun obligationCard(o: Obligation): View {
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16,14,16,14); setBackgroundColor(Color.WHITE) }
        val fmt = SimpleDateFormat("dd MMM yyyy", Locale.FRANCE)
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(text(o.category.uppercase(Locale.FRANCE), 10, teal, true))
        left.addView(text(o.title, 16, navy, true).apply { setPadding(0,4,0,3) })
        left.addView(text("Échéance : ${fmt.format(o.due.time)}", 12, Color.DKGRAY, false))
        top.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
        val cb = CheckBox(this).apply {
            text = "Fait"; isChecked = Store.done(this@MainActivity, o.id)
            setOnCheckedChangeListener { _, checked ->
                Store.setDone(this@MainActivity, o.id, checked)
                if (checked) ReminderScheduler.cancel(this@MainActivity, o.id)
                else ReminderScheduler.schedule(this@MainActivity, o)
                render()
            }
        }
        top.addView(cb)
        card.addView(top)
        card.addView(text(o.detail, 12, Color.GRAY, false).apply { setPadding(0,10,0,0) })
        return card
    }

    private fun text(s: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        text = s; textSize = size.toFloat(); setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }
    private fun match() = LinearLayout.LayoutParams(-1, -2)
    private fun margin(p: LinearLayout.LayoutParams, t:Int,b:Int,l:Int,r:Int) = p.apply { setMargins(l,dp(t),r,dp(b)) }
    private fun dp(v:Int) = (v * resources.displayMetrics.density).toInt()

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
    }
    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("sarl_deadlines", "Échéances SARL", NotificationManager.IMPORTANCE_HIGH)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

object ReminderScheduler {
    fun scheduleAll(c: Context, list: List<Obligation>) = list.filter { !Store.done(c,it.id) }.forEach { schedule(c,it) }
    fun schedule(c: Context, o: Obligation) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        listOf(7,3,1,0).forEach { days ->
            val whenAt = o.due.clone() as Calendar
            whenAt.add(Calendar.DAY_OF_YEAR, -days)
            if (whenAt.timeInMillis <= System.currentTimeMillis()) return@forEach
            val intent = Intent(c, ReminderReceiver::class.java).apply {
                putExtra("title", o.title); putExtra("category", o.category)
                putExtra("days", days); putExtra("id", o.id); putExtra("detail", o.detail)
            }
            val pi = PendingIntent.getBroadcast(c, (o.id + days).hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenAt.timeInMillis, pi)
        }
    }
    fun cancel(c: Context, id: String) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        listOf(7,3,1,0).forEach { d ->
            val i = Intent(c, ReminderReceiver::class.java)
            val pi = PendingIntent.getBroadcast(c, (id+d).hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            am.cancel(pi)
        }
    }
    fun cancelAll(c: Context, list: List<Obligation>) = list.forEach { cancel(c,it.id) }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: "Échéance SARL"
        val days = intent.getIntExtra("days",0)
        val whenText = when(days) { 7 -> "dans 7 jours"; 3 -> "dans 3 jours"; 1 -> "demain"; else -> "aujourd'hui" }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context,"sarl_deadlines") else Notification.Builder(context)
        notification.setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("SARL Manager DZ • $whenText")
            .setContentText(title)
            .setStyle(Notification.BigTextStyle().bigText("$title : échéance $whenText. Ouvrez l'application pour vérifier et marquer comme effectué."))
            .setAutoCancel(true)
        manager.notify((intent.getStringExtra("id") ?: title).hashCode() + days, notification.build())
    }
}
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Store.reminders(context)) {
            // Alarms are recreated on next app launch; users should open the app after reboot.
        }
    }
}
