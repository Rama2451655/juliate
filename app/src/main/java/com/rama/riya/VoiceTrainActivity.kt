package com.rama.riya

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * "Voice Match" screen in the style of iOS Settings and the "Set Up Hey Siri" assistant:
 *  - Home: status, on/off switch, strictness, Train / Improve / Test / Remove
 *  - Training: one simple phrase at a time, live Siri wave, progress dots, instant feedback
 *  - Test: say anything and see a match percentage, so you can check that other people are ignored
 * All microphone work is done by RiyaService; this screen only shows what VoiceTrain says.
 */
class VoiceTrainActivity : Activity() {

    private val blue = Color.parseColor("#0A84FF")
    private val green = Color.parseColor("#30D158")
    private val red = Color.parseColor("#FF453A")
    private val orange = Color.parseColor("#FF9F0A")
    private val grey = Color.parseColor("#8E8E93")
    private val cell = Color.parseColor("#1C1C1E")
    private val sep = Color.parseColor("#38383A")
    private val semi: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var prefs: SharedPreferences
    private lateinit var root: FrameLayout
    private lateinit var homePage: ScrollView
    private lateinit var runPage: LinearLayout

    // home widgets
    private lateinit var heroDot: TextView
    private lateinit var heroTitle: TextView
    private lateinit var heroSub: TextView
    private lateinit var lockSwitch: Switch
    private lateinit var trainRowTitle: TextView
    private val segViews = ArrayList<TextView>()
    private var settingSwitch = false

    // run widgets
    private lateinit var topBtn: TextView
    private lateinit var bigText: TextView
    private lateinit var subText: TextView
    private lateinit var wave: SiriWaveView
    private lateinit var dots: LinearLayout
    private lateinit var meterBox: LinearLayout
    private lateinit var meterFill: View
    private lateinit var meterRest: View
    private lateinit var scoreText: TextView
    private lateinit var heardText: TextView
    private lateinit var actions: LinearLayout
    private var dotsFor = -1
    private var lastBig = ""
    private var runShowing = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        val r = dp(radius).toFloat()
        return when (color) {
            cell -> Fx.glass(r, resources.displayMetrics.density)
            Color.parseColor("#2C2C2E") -> Fx.inset(r)
            blue -> Fx.accent(r)
            else -> GradientDrawable().apply { setColor(color); cornerRadius = r }
        }
    }

    private fun text(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) typeface = semi
    }

    private fun pressable(v: View) {
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().alpha(0.6f).setDuration(60).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().alpha(1f).setDuration(200).start()
            }
            false
        }
    }

    private fun hasPrint() = !prefs.getString("voice_print", "").isNullOrBlank()
    private fun sampleCount() = prefs.getString("voice_prints", "").orEmpty().split(";").count { it.isNotBlank() }
    private fun serviceUp() = RiyaService.state != "stopped" && RiyaService.instance != null
    private fun name() = prefs.getString("name", AppInfo.NAME) ?: AppInfo.NAME

    // ---------------------------------------------------------------- build
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("riya", Context.MODE_PRIVATE)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        root = FrameLayout(this).apply { background = AuroraDrawable(resources.displayMetrics.density) }
        @Suppress("DEPRECATION")
        root.setOnApplyWindowInsetsListener { v, i ->
            val top = if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars()).top else i.systemWindowInsetTop
            val bottom = if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars()).bottom else i.systemWindowInsetBottom
            v.setPadding(0, top, 0, bottom)
            i
        }
        homePage = buildHome()
        runPage = buildRun()
        runPage.visibility = View.GONE
        root.addView(homePage, FrameLayout.LayoutParams(-1, -1))
        root.addView(runPage, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        refreshHome()
    }

    private fun group(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(cell, 14)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18); marginStart = dp(16); marginEnd = dp(16) }
    }

    private fun footer(t: String) = text(t, 13f, grey).apply {
        setPadding(dp(32), dp(8), dp(32), 0)
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(sep)
        layoutParams = LinearLayout.LayoutParams(-1, 1).apply { marginStart = dp(16) }
    }

    /** One iOS list row: title (+ optional subtitle) and a chevron. */
    private fun row(title: String, sub: String?, color: Int, chevron: Boolean, onClick: () -> Unit): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            minimumHeight = dp(52)
            isClickable = true
            setOnClickListener { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); onClick() }
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        val t = text(title, 17f, color)
        col.addView(t)
        if (sub != null) col.addView(text(sub, 13f, grey).apply { setPadding(0, dp(2), 0, 0) })
        r.addView(col)
        if (chevron) r.addView(text("\u203A", 24f, Color.parseColor("#636366")))
        pressable(r)
        r.tag = t
        return r
    }

    private fun buildHome(): ScrollView {
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, dp(40)) }

        // nav bar: "Done" like iOS
        val nav = LinearLayout(this).apply { gravity = Gravity.END; setPadding(dp(20), dp(10), dp(20), 0) }
        nav.addView(text("Done", 17f, blue, true).apply { isClickable = true; setOnClickListener { finish() }; pressable(this) })
        c.addView(nav)

        c.addView(text("Voice Match", 34f, Color.WHITE, true).apply { setPadding(dp(20), dp(6), dp(20), 0) })

        // hero
        val hero = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(24), dp(22), dp(24), dp(4)) }
        heroDot = TextView(this).apply {
            text = "\uD83C\uDF99"; textSize = 38f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(96), dp(96))
        }
        heroTitle = text("", 22f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(14), 0, 0) }
        heroSub = text("", 15f, grey).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) }
        hero.addView(heroDot); hero.addView(heroTitle); hero.addView(heroSub)
        c.addView(hero)

        // switch + strictness
        val g1 = group()
        val sw = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(10)); minimumHeight = dp(52) }
        sw.addView(text("Only respond to my voice", 17f, Color.WHITE).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        lockSwitch = Switch(this).apply {
            val st = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            thumbTintList = ColorStateList(st, intArrayOf(Color.WHITE, Color.WHITE))
            trackTintList = ColorStateList(st, intArrayOf(green, Color.parseColor("#39393D")))
            setOnCheckedChangeListener { _, on -> if (!settingSwitch) onLockToggled(on) }
        }
        sw.addView(lockSwitch)
        g1.addView(sw)
        g1.addView(divider())
        val sensWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(14)) }
        sensWrap.addView(text("Match strictness", 13f, grey))
        val seg = LinearLayout(this).apply {
            background = rounded(Color.parseColor("#2C2C2E"), 9)
            setPadding(dp(2), dp(2), dp(2), dp(2))
            layoutParams = LinearLayout.LayoutParams(-1, dp(36)).apply { topMargin = dp(8) }
        }
        arrayOf("Strict", "Normal", "Relaxed").forEachIndexed { i, n ->
            val v = text(n, 14f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
                setOnClickListener { prefs.edit().putInt("voice_sens", i).apply(); refreshSeg() }
            }
            segViews.add(v); seg.addView(v)
        }
        sensWrap.addView(seg)
        g1.addView(sensWrap)
        c.addView(g1)
        c.addView(footer("If ${name()} says \u201Cnot your voice\u201D too often, choose Relaxed. If other people can wake her, choose Strict."))

        // actions
        val g2 = group()
        g2.addView(row("Quick setup", "6 phrases, about 20 seconds", blue, true) { begin("quick") })
        g2.addView(divider())
        val train = row("Full training", null, blue, true) { begin("start") }
        trainRowTitle = train.tag as TextView
        g2.addView(train)
        g2.addView(divider())
        g2.addView(row("Improve accuracy", "Say 6 more phrases in new conditions to make it more reliable", Color.WHITE, true) {
            if (!hasPrint()) Toast.makeText(this, "Set up Voice Match first", Toast.LENGTH_SHORT).show() else begin("append")
        })
        g2.addView(divider())
        g2.addView(row("Test my voice", "See how well she knows you, or let a friend try", Color.WHITE, true) {
            if (!hasPrint()) Toast.makeText(this, "Set up Voice Match first", Toast.LENGTH_SHORT).show() else begin("test")
        })
        c.addView(g2)

        val g3 = group()
        g3.addView(row("Remove my voice", null, red, false) { confirmRemove() })
        c.addView(g3)

        c.addView(footer("Tips for a good voice print: train in a quiet room, hold the phone about an arm\u2019s length away and speak the way you normally do. Your voice print stays on this phone."))

        return ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(c) }
    }

    private fun buildRun(): LinearLayout {
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; isClickable = true }

        val nav = LinearLayout(this).apply { setPadding(dp(20), dp(12), dp(20), 0) }
        topBtn = text("Cancel", 17f, blue, true).apply { isClickable = true; setOnClickListener { endRun() }; pressable(this) }
        nav.addView(topBtn)
        c.addView(nav)

        c.addView(View(this), LinearLayout.LayoutParams(-1, 0, 0.6f))

        bigText = text("", 30f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(dp(28), 0, dp(28), 0) }
        subText = text("", 16f, grey).apply { gravity = Gravity.CENTER; setPadding(dp(32), dp(10), dp(32), 0) }
        c.addView(bigText); c.addView(subText)

        wave = SiriWaveView(this)
        c.addView(wave, LinearLayout.LayoutParams(-1, dp(190)).apply { topMargin = dp(14) })

        dots = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) }
        c.addView(dots, LinearLayout.LayoutParams(-1, -2))

        meterBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; weightSum = 100f; background = rounded(Color.parseColor("#2C2C2E"), 6) }
        meterFill = View(this).apply { background = rounded(green, 6) }
        meterRest = View(this)
        meterBox.addView(meterFill, LinearLayout.LayoutParams(0, -1, 0f))
        meterBox.addView(meterRest, LinearLayout.LayoutParams(0, -1, 100f))
        c.addView(meterBox, LinearLayout.LayoutParams(-1, dp(12)).apply { marginStart = dp(48); marginEnd = dp(48); topMargin = dp(10) })
        scoreText = text("", 20f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) }
        c.addView(scoreText)

        heardText = text("", 14f, grey).apply { gravity = Gravity.CENTER; setPadding(dp(32), dp(10), dp(32), 0); setTypeface(typeface, Typeface.ITALIC) }
        c.addView(heardText)

        c.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))

        actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), 0, dp(24), dp(24)) }
        c.addView(actions)
        return c
    }

    private fun button(label: String, filled: Boolean, onClick: () -> Unit) = text(label, 17f, if (filled) Color.WHITE else blue, true).apply {
        gravity = Gravity.CENTER
        background = rounded(if (filled) blue else Color.parseColor("#2C2C2E"), 14)
        isClickable = true
        setOnClickListener { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); onClick() }
        layoutParams = LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(10) }
        pressable(this)
    }

    // ---------------------------------------------------------------- home state
    private fun refreshSeg() {
        val cur = prefs.getInt("voice_sens", 1)
        segViews.forEachIndexed { i, v ->
            v.background = if (i == cur) rounded(Color.parseColor("#636366"), 7) else null
            v.setTextColor(if (i == cur) Color.WHITE else grey)
        }
    }

    private fun refreshHome() {
        val has = hasPrint()
        val on = has && prefs.getBoolean("voice_lock", false)
        val ringColor = if (on) green else if (has) orange else blue
        heroDot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.argb(40, Color.red(ringColor), Color.green(ringColor), Color.blue(ringColor))); setStroke(dp(3), ringColor) }
        heroTitle.text = if (on) "Locked to your voice" else if (has) "Voice trained, lock is off" else "Not set up yet"
        val q = prefs.getInt("voice_quality", 0)
        val qLine = if (has && q > 0) "\nPrint quality " + q + "%  \u00B7  " + (if (q >= 80) "excellent" else if (q >= 60) "good" else "fair: use Improve accuracy") else ""
        heroSub.text = if (on) "${name()} ignores everyone else.\n" + sampleCount() + " voice samples saved" + qLine
            else if (has) "Turn the switch on so ${name()} answers only to you."
            else "Train ${name()} to know your voice. It takes about 30 seconds."
        settingSwitch = true
        lockSwitch.isChecked = on
        settingSwitch = false
        trainRowTitle.text = if (has) "Train again from scratch (14 phrases, best accuracy)" else "Full training (14 phrases, best accuracy)"
        refreshSeg()
    }

    private fun onLockToggled(on: Boolean) {
        if (on && !hasPrint()) {
            Toast.makeText(this, "Set up Voice Match first", Toast.LENGTH_SHORT).show()
            refreshHome()
            return
        }
        prefs.edit().putBoolean("voice_lock", on).apply()
        restartService()
        refreshHome()
    }

    private fun confirmRemove() {
        if (!hasPrint()) { Toast.makeText(this, "Nothing to remove", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this)
            .setTitle("Remove your voice?")
            .setMessage("${name()} will answer to anyone again until you set up Voice Match.")
            .setPositiveButton("Remove") { _, _ ->
                prefs.edit().remove("voice_print").remove("voice_prints").remove("voice_thresh")
                    .putBoolean("voice_lock", false).putBoolean("voice_enroll", false).apply()
                restartService()
                refreshHome()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun restartService() {
        if (!serviceUp()) return
        val i = Intent(this, RiyaService::class.java)
        stopService(i)
        startForegroundService(i)
    }

    // ---------------------------------------------------------------- training / test run
    private fun begin(cmd: String) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 11)
            Toast.makeText(this, "Allow the microphone, then tap again", Toast.LENGTH_LONG).show()
            return
        }
        VoiceTrain.reset()
        VoiceTrain.uiOpen = true
        VoiceTrain.phase = VoiceTrain.WAIT
        VoiceTrain.total = when (cmd) { "append", "quick" -> 6; else -> 14 }
        lastBig = ""
        dotsFor = -1
        runShowing = true
        homePage.visibility = View.GONE
        runPage.visibility = View.VISIBLE
        runPage.alpha = 0f
        runPage.animate().alpha(1f).setDuration(220).start()
        render()

        val svc = RiyaService.instance
        if (svc != null && serviceUp() && svc.canTrain()) {
            svc.trainCommand(cmd)
        } else {
            VoiceTrain.pending = cmd          // the service picks it up as soon as its ears are ready
            val i = Intent(this, RiyaService::class.java)
            stopService(i)
            startForegroundService(i)
        }
        ui.postDelayed({
            if (runShowing && VoiceTrain.phase == VoiceTrain.WAIT) {
                VoiceTrain.phase = VoiceTrain.ERROR
                VoiceTrain.message = "The microphone did not start. Check that ${name()} has microphone permission, then try again."
                render()
            }
        }, 20000L)
    }

    private fun endRun() {
        if (!runShowing) return
        runShowing = false
        VoiceTrain.pending = null
        VoiceTrain.uiOpen = false
        try { RiyaService.instance?.trainCommand("cancel") } catch (e: Exception) { }
        VoiceTrain.reset()
        runPage.visibility = View.GONE
        homePage.visibility = View.VISIBLE
        refreshHome()
    }

    private fun buildDots(total: Int) {
        dots.removeAllViews()
        for (i in 0 until total) {
            val d = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#3A3A3C")) } }
            dots.addView(d, LinearLayout.LayoutParams(dp(11), dp(11)).apply { marginStart = dp(5); marginEnd = dp(5) })
        }
        dotsFor = total
    }

    private fun paintDots(step: Int, active: Boolean, all: Boolean) {
        for (i in 0 until dots.childCount) {
            val v = dots.getChildAt(i)
            val col = when {
                all || i < step -> green
                i == step && active -> blue
                else -> Color.parseColor("#3A3A3C")
            }
            (v.background as? GradientDrawable)?.setColor(col)
        }
    }

    private fun pulseDot(index: Int) {
        if (index < 0 || index >= dots.childCount) return
        dots.getChildAt(index).animate().scaleX(1.7f).scaleY(1.7f).setDuration(130).withEndAction {
            dots.getChildAt(index)?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(160)?.start()
        }.start()
    }

    private fun setMeter(score: Int, color: Int) {
        (meterFill.background as? GradientDrawable)?.setColor(color)
        (meterFill.layoutParams as LinearLayout.LayoutParams).weight = score.toFloat()
        (meterRest.layoutParams as LinearLayout.LayoutParams).weight = (100 - score).toFloat()
        meterBox.requestLayout()
    }

    private fun setBig(t: String, color: Int) {
        if (t != lastBig) {
            lastBig = t
            bigText.alpha = 0f
            bigText.translationY = dp(10).toFloat()
            bigText.animate().alpha(1f).translationY(0f).setDuration(240).start()
        }
        bigText.text = t
        bigText.setTextColor(color)
    }

    private fun render() {
        if (!runShowing) return
        val ph = VoiceTrain.phase
        val testMode = ph == VoiceTrain.TEST || ph == VoiceTrain.TEST_YES || ph == VoiceTrain.TEST_NO
        if (!testMode && ph != VoiceTrain.ERROR && dotsFor != VoiceTrain.total) buildDots(VoiceTrain.total)

        dots.visibility = if (testMode || ph == VoiceTrain.ERROR || ph == VoiceTrain.WAIT && dotsFor < 0) View.GONE else View.VISIBLE
        meterBox.visibility = if (ph == VoiceTrain.TEST_YES || ph == VoiceTrain.TEST_NO || ph == VoiceTrain.DONE) View.VISIBLE else View.GONE
        scoreText.visibility = meterBox.visibility
        heardText.text = if (VoiceTrain.heard.isNotBlank() && (testMode || ph == VoiceTrain.RETRY)) "\u201C" + VoiceTrain.heard + "\u201D" else ""
        actions.removeAllViews()
        topBtn.text = if (ph == VoiceTrain.DONE || ph == VoiceTrain.ERROR) "Done" else "Cancel"

        when (ph) {
            VoiceTrain.WAIT -> {
                setBig("Getting ready\u2026", Color.WHITE)
                subText.text = "Starting the microphone"
                wave.mode = "thinking"
            }
            VoiceTrain.LISTEN -> {
                setBig("\u201C" + VoiceTrain.prompt + "\u201D", Color.WHITE)
                subText.text = "Say the phrase above  \u00B7  " + (VoiceTrain.step + 1) + " of " + VoiceTrain.total +
                    (if (VoiceTrain.tip.isNotBlank()) "\n" + VoiceTrain.tip else "")
                subText.setTextColor(grey)
                paintDots(VoiceTrain.step, true, false)
                wave.mode = "listening"
            }
            VoiceTrain.GOOD -> {
                subText.text = "\u2713 Got it"
                subText.setTextColor(green)
                paintDots(VoiceTrain.step, false, false)
                pulseDot(VoiceTrain.step - 1)
                wave.mode = "speaking"
                root.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP)
            }
            VoiceTrain.RETRY -> {
                subText.text = VoiceTrain.message
                subText.setTextColor(orange)
                wave.mode = "idle"
                root.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.KEYBOARD_TAP)
            }
            VoiceTrain.DONE -> {
                setBig("Voice trained", green)
                subText.text = VoiceTrain.message
                subText.setTextColor(grey)
                paintDots(VoiceTrain.total, false, true)
                val qc = if (VoiceTrain.score >= 60) green else orange
                setMeter(VoiceTrain.score, qc)
                scoreText.text = "Voice print quality " + VoiceTrain.score + "%"
                scoreText.setTextColor(qc)
                wave.mode = "speaking"
                actions.addView(button("Test my voice", true) { begin("test") })
                actions.addView(button("Done", false) { endRun() })
            }
            VoiceTrain.TEST -> {
                setBig("Say anything", Color.WHITE)
                subText.text = VoiceTrain.message
                subText.setTextColor(grey)
                wave.mode = "listening"
            }
            VoiceTrain.TEST_YES -> {
                setBig("\u2713 That\u2019s you", green)
                subText.text = VoiceTrain.message + " Say something else, or ask a friend to try."
                subText.setTextColor(grey)
                setMeter(VoiceTrain.score, green)
                scoreText.text = VoiceTrain.score.toString() + "% match"
                scoreText.setTextColor(green)
                wave.mode = "speaking"
            }
            VoiceTrain.TEST_NO -> {
                setBig("\u2715 Not recognised", red)
                subText.text = VoiceTrain.message
                subText.setTextColor(grey)
                setMeter(VoiceTrain.score, red)
                scoreText.text = VoiceTrain.score.toString() + "% match"
                scoreText.setTextColor(red)
                wave.mode = "thinking"
            }
            VoiceTrain.ERROR -> {
                setBig("Couldn\u2019t continue", red)
                subText.text = VoiceTrain.message
                subText.setTextColor(grey)
                wave.mode = "idle"
                actions.addView(button("Close", false) { endRun() })
            }
        }
    }

    // ---------------------------------------------------------------- lifecycle
    override fun onResume() {
        super.onResume()
        VoiceTrain.listener = { runOnUiThread { render() } }
        refreshHome()
    }

    override fun onPause() {
        VoiceTrain.listener = null
        super.onPause()
    }

    override fun onStop() {
        // leaving the screen: never leave the assistant stuck in training / test mode
        if (runShowing) endRun()
        super.onStop()
    }

    override fun onDestroy() {
        VoiceTrain.uiOpen = false
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (runShowing) endRun() else super.onBackPressed()
    }
}
