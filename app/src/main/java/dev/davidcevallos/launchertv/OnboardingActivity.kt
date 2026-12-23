package dev.davidcevallos.launchertv

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

/**
 * Guía interactiva de primer arranque (también reabrible en cualquier momento desde Personalizar).
 * 100 % navegable con D-pad + OK + Atrás, diseñada para leerse a 3 metros de distancia.
 */
class OnboardingActivity : BaseActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private lateinit var prefs: LauncherPrefs
    private lateinit var stepCounter: TextView
    private lateinit var stepTitle: TextView
    private lateinit var stepBody: TextView
    private lateinit var stepActions: LinearLayout

    private var stepIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)
        prefs = LauncherPrefs(this)

        stepCounter = findViewById(R.id.stepCounter)
        stepTitle = findViewById(R.id.stepTitle)
        stepBody = findViewById(R.id.stepBody)
        stepActions = findViewById(R.id.stepActions)

        findViewById<android.view.View>(R.id.card).background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xD90B1020.toInt(), 0xEE060914.toInt()),
        ).apply {
            cornerRadius = dpi(28f).toFloat()
            setStroke(dpi(1f), 0x40FFFFFF)
        }
        showWallpaperBackdrop(findViewById<ImageView>(R.id.backdrop), io, main)
        stepIndex = savedInstanceState?.getInt("step", 0) ?: 0
        renderStep()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("step", stepIndex)
    }

    override fun onResume() {
        super.onResume()
        renderStep()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stepIndex > 0) {
            stepIndex--
            renderStep()
        } else {
            finishOnboarding()
        }
    }

    private fun renderStep() {
        stepActions.removeAllViews()
        stepCounter.text = getString(R.string.onboarding_step_of, stepIndex + 1, TOTAL_STEPS)

        when (stepIndex) {
            0 -> {
                stepTitle.text = getString(R.string.onboarding_s1_title)
                val currentName = prefs.userName
                val greetingPreview = HeaderController.welcomeFor(currentName)
                stepBody.text = getString(R.string.onboarding_s1_body, greetingPreview)
                addRow(getString(R.string.onboarding_s1_name_btn), if (currentName.isBlank()) "Opcional" else currentName) {
                    Dialogs.askUserName(this, prefs.userName) {
                        prefs.userName = it
                        renderStep()
                    }
                }
                val next = addRow(getString(R.string.onboarding_next), "▶", accent = true) {
                    stepIndex = 1
                    renderStep()
                }
                addRow(getString(R.string.onboarding_skip), "OK") { finishOnboarding() }
                next.requestFocus()
            }

            1 -> {
                val count = AppRepository(this).pinnedPackages().size
                stepTitle.text = getString(R.string.onboarding_s2_title)
                stepBody.text = getString(R.string.onboarding_s2_body, count)
                addRow(getString(R.string.onboarding_s2_edit_btn), "OK") {
                    startActivity(Intent(this, DockEditorActivity::class.java))
                }
                val next = addRow(getString(R.string.onboarding_next), "▶", accent = true) {
                    stepIndex = 2
                    renderStep()
                }
                addRow(getString(R.string.onboarding_prev), "◀") { stepIndex = 0; renderStep() }
                next.requestFocus()
            }

            2 -> {
                stepTitle.text = getString(R.string.onboarding_s3_title)
                stepBody.text = getString(R.string.onboarding_s3_body)
                val next = addRow(getString(R.string.onboarding_next), "▶", accent = true) {
                    stepIndex = 3
                    renderStep()
                }
                addRow(getString(R.string.onboarding_prev), "◀") { stepIndex = 1; renderStep() }
                next.requestFocus()
            }

            3 -> {
                stepTitle.text = getString(R.string.onboarding_s4_title)
                stepBody.text = getString(R.string.onboarding_s4_body)
                addRow(getString(R.string.onboarding_s4_upload_btn), "OK") {
                    startActivity(Intent(this, UploadWallpaperActivity::class.java))
                }
                addRow(getString(R.string.web_remote_title), "OK") {
                    startActivity(Intent(this, WebRemoteActivity::class.java))
                }
                val next = addRow(getString(R.string.onboarding_next), "▶", accent = true) {
                    stepIndex = 4
                    renderStep()
                }
                addRow(getString(R.string.onboarding_prev), "◀") { stepIndex = 2; renderStep() }
                next.requestFocus()
            }

            else -> {
                val isDefault = DefaultLauncherHelper.status(this) is DefaultLauncherHelper.DefaultStatus.IsDefault
                stepTitle.text = getString(R.string.onboarding_s5_title)
                stepBody.text = getString(
                    if (isDefault) R.string.onboarding_s5_body_done else R.string.onboarding_s5_body,
                )
                if (!isDefault) {
                    addRow(getString(R.string.onboarding_s5_default_btn), "OK") {
                        startActivity(Intent(this, DefaultLauncherGuideActivity::class.java))
                    }
                }
                val done = addRow(getString(R.string.onboarding_finish), "✓", accent = true) {
                    finishOnboarding()
                }
                addRow(getString(R.string.onboarding_prev), "◀") { stepIndex = 3; renderStep() }
                done.requestFocus()
            }
        }
    }

    private fun addRow(label: String, hint: String, accent: Boolean = false, onClick: () -> Unit): android.view.View {
        val row = SettingRow(this, label, arrows = false)
        row.value.text = hint
        row.value.setTextColor(if (accent) Theme.accent(this) else 0xB3FFFFFF.toInt())
        row.onStep = { onClick() }
        stepActions.addView(row.view)
        return row.view
    }

    private fun finishOnboarding() {
        prefs.onboardingDone = true
        finish()
    }

    private companion object {
        const val TOTAL_STEPS = 5
    }
}
