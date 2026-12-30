package dev.fudan

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import dev.fudan.core.Advice
import dev.fudan.core.Baseline
import dev.fudan.core.DayRecord
import dev.fudan.core.DemoData
import dev.fudan.core.Lang
import dev.fudan.core.Metric
import dev.fudan.core.computeBaselines
import dev.fudan.core.detectInsights
import dev.fudan.core.mergeDayRecords
import dev.fudan.data.HealthConnectSource
import dev.fudan.data.LocalStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale

/**
 * One screen: today's card against your own baseline, the insights it
 * produced (with their numbers), and the connect button. All analysis is
 * the pure core; this activity only moves data in and out.
 */
class MainActivity : Activity() {
    private val lang: Lang get() = if (Locale.getDefault().language == "ja") Lang.JA else Lang.EN
    private lateinit var store: LocalStore
    private lateinit var root: LinearLayout
    private val job = Job()
    private val scope = CoroutineScope(Dispatchers.Main + job)
    private var records: List<DayRecord> = emptyList()
    private var showingDemo = false
    private var statusMessage: String? = null

    private fun t(ja: String, en: String): String = if (lang == Lang.JA) ja else en

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = LocalStore(this)
        records = store.load()
        showingDemo = records.isEmpty()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        setContentView(ScrollView(this).apply { addView(root) })
        render()
    }

    override fun onDestroy() {
        job.cancel()
        super.onDestroy()
    }

    private fun displayRecords(): List<DayRecord> =
        if (showingDemo) DemoData.history(LocalDate.now().toEpochDay()) else records

    private fun render() {
        root.removeAllViews()
        val today = LocalDate.now().toEpochDay()
        val data = displayRecords()
        val baselines = computeBaselines(data, today)
        val todayRecord = data.firstOrNull { it.epochDay == today }

        root.addView(label(t("ふだん", "Fudan"), 26f, bold = true))
        root.addView(label(
            t("あなたの普段と比べて、今日はどうかをお知らせします。",
              "How today compares with your own usual."),
            14f))

        statusMessage?.let { root.addView(label(it, 14f)) }
        if (showingDemo) {
            root.addView(label(
                t("いまはサンプルデータを表示しています。Health Connect と連携すると、あなたのデータに置き換わります。",
                  "Showing sample data. Connect Health Connect to replace it with yours."),
                14f))
        }

        root.addView(label(t("今日", "Today"), 20f, bold = true, topMargin = 32))
        for (metric in Metric.entries) {
            val value = todayRecord?.let { metric.of(it) }
            val base = baselines[metric]
            val line = StringBuilder()
            line.append(Advice.metricLabel(metric, lang)).append(": ")
            if (value == null) {
                line.append(t("データなし", "no data"))
            } else {
                line.append(Advice.formatValue(metric, value))
                val unit = Advice.unit(metric, lang)
                if (unit.isNotEmpty()) line.append(" ").append(unit)
                if (base != null && base.ready) {
                    val d = value - base.median
                    val sign = when {
                        Math.abs(d) < 0.5 -> t("（普段どおり）", " (about usual)")
                        d > 0 -> t("（普段より +${Advice.formatValue(metric, d)}）", " (+${Advice.formatValue(metric, d)} vs usual)")
                        else -> t("（普段より -${Advice.formatValue(metric, -d)}）", " (-${Advice.formatValue(metric, -d)} vs usual)")
                    }
                    line.append(sign)
                }
            }
            root.addView(label(line.toString(), 16f))
        }

        val anyReady = baselines.values.any { it.ready }
        root.addView(label(
            if (anyReady) t("あなたの普段: できています", "Your baseline: ready")
            else t("あなたの普段: 学習中です（${Baseline.MIN_SAMPLES}日分のデータがたまると助言が始まります）",
                   "Your baseline: still learning (${Baseline.MIN_SAMPLES} days of data needed before advice starts)"),
            14f, topMargin = 24))

        root.addView(label(t("気づき", "Noticed"), 20f, bold = true, topMargin = 32))
        val insights = detectInsights(data, today)
        if (insights.isEmpty()) {
            root.addView(label(
                t("いまのところ、普段と大きく違う点はありません。",
                  "Nothing stands out against your usual right now."),
                15f))
        } else {
            for (insight in insights) {
                root.addView(label(Advice.text(insight, lang), 15f, topMargin = 12))
            }
        }

        root.addView(Button(this).apply {
            text = t("Health Connect と連携する", "Connect Health Connect")
            setOnClickListener { connect() }
        })

        root.addView(label(
            t("このアプリは通信しません。データはこの端末の中だけにあり、外部に送信されることはありません。",
              "This app never connects to a network. Your data stays on this device and is never sent anywhere."),
            12f, topMargin = 32))
    }

    private fun label(text: String, sizeSp: Float, bold: Boolean = false, topMargin: Int = 0): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            if (bold) setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { this.topMargin = topMargin }
            gravity = Gravity.START
        }

    private fun connect() {
        when (HealthConnectSource.sdkStatus(this)) {
            HealthConnectClient.SDK_AVAILABLE -> Unit
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                statusMessage = t("Health Connect の更新が必要です。", "Health Connect needs an update.")
                render(); return
            }
            else -> {
                statusMessage = t("この端末では Health Connect が使えません。", "Health Connect is not available on this device.")
                render(); return
            }
        }
        val source = HealthConnectSource(this)
        val client = source.clientOrNull()
        if (client == null) {
            statusMessage = t("Health Connect を開けませんでした。", "Could not open Health Connect.")
            render(); return
        }
        scope.launch {
            val granted = withContext(Dispatchers.IO) {
                client.permissionController.getGrantedPermissions()
            }
            if (granted.containsAll(HealthConnectSource.PERMISSIONS)) {
                fetch(source, client)
            } else {
                val contract = PermissionController.createRequestPermissionResultContract()
                @Suppress("DEPRECATION")
                try {
                    startActivityForResult(contract.createIntent(this@MainActivity, HealthConnectSource.PERMISSIONS), REQ_PERMISSIONS)
                } catch (e: ActivityNotFoundException) {
                    // The provider reported available but has no permission
                    // activity on this device (seen on test-farm devices).
                    // Degrade to the same message as the other failures
                    // instead of crashing.
                    statusMessage = t("Health Connect を開けませんでした。", "Could not open Health Connect.")
                    render()
                }
            }
        }
    }

    @Deprecated("Permission contract is driven manually so no AndroidX Activity base class is needed")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PERMISSIONS) return
        val contract = PermissionController.createRequestPermissionResultContract()
        val granted = contract.parseResult(resultCode, data)
        if (granted.containsAll(HealthConnectSource.PERMISSIONS)) {
            val source = HealthConnectSource(this)
            val client = source.clientOrNull()
            if (client != null) fetch(source, client)
        } else {
            statusMessage = t("権限が許可されなかったため、連携していません。", "Permissions were not granted; nothing was connected.")
            render()
        }
    }

    private fun fetch(source: HealthConnectSource, client: HealthConnectClient) {
        scope.launch {
            val fresh = withContext(Dispatchers.IO) { source.readDays(client, 30) }
            if (fresh.isEmpty()) {
                statusMessage = t("Health Connect にまだデータがありませんでした。", "No data in Health Connect yet.")
            } else {
                records = mergeDayRecords(records, fresh)
                store.save(records)
                showingDemo = false
                statusMessage = t("連携しました。", "Connected.")
            }
            render()
        }
    }

    companion object {
        private const val REQ_PERMISSIONS = 1001
    }
}
