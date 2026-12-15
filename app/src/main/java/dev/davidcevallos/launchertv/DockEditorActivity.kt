package dev.davidcevallos.launchertv

import android.app.AlertDialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Editor dedicado del dock de inicio, 100 % navegable solo con D-pad + OK + Atrás
 * (sin requerir tecla MENÚ, ausente en muchos controles modernos de Android TV / TCL).
 * Permite elegir apps instaladas, reordenarlas dentro de cada sección, moverlas de sección y quitarlas.
 */
class DockEditorActivity : BaseActivity() {

    private lateinit var repo: AppRepository
    private lateinit var list: LinearLayout
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private var installedApps: List<AppEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dock_editor)
        repo = AppRepository(this)
        list = findViewById(R.id.list)
        findViewById<android.view.View>(R.id.panel).background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xCC0B1020.toInt(), 0xE6060914.toInt()),
        ).apply {
            cornerRadius = dpi(28f).toFloat()
            setStroke(dpi(1f), 0x40FFFFFF)
        }
        showWallpaperBackdrop(findViewById<ImageView>(R.id.backdrop), io, main)
        loadApps(focusIndex = 1)
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun loadApps(focusIndex: Int) {
        io.execute {
            val all = repo.allApps()
            main.post {
                if (isFinishing || isDestroyed) return@post
                installedApps = all
                render(focusIndex)
            }
        }
    }

    private fun render(focusIndex: Int) {
        list.removeAllViews()
        val sections = repo.sections()
        val byPkg = installedApps.associateBy { it.packageName }
        val pinnedSet = HashSet<String>()

        sections.forEachIndexed { secIndex, section ->
            addHeader("${section.title.uppercase()} (${section.packages.count { it in byPkg }})")
            val visiblePkgs = section.packages.filter { it in byPkg }
            if (visiblePkgs.isEmpty()) {
                val empty = SettingRow(this, getString(R.string.dock_editor_empty_section), arrows = false)
                empty.value.text = ""
                list.addView(empty.view)
            } else {
                visiblePkgs.forEachIndexed { pos, pkg ->
                    pinnedSet += pkg
                    val label = byPkg[pkg]?.label ?: pkg
                    val row = SettingRow(this, "${pos + 1}. $label", arrows = false)
                    row.value.text = getString(R.string.dock_editor_row_hint)
                    row.value.setTextColor(0xB3FFFFFF.toInt())
                    row.onStep = { openPinnedMenu(secIndex, pkg, label, sections) }
                    list.addView(row.view)
                }
            }
        }

        addHeader(getString(R.string.dock_editor_available_header))
        val available = installedApps.filter { it.packageName !in pinnedSet }
        if (available.isEmpty()) {
            val row = SettingRow(this, getString(R.string.dock_editor_all_pinned), arrows = false)
            row.value.text = "✓"
            list.addView(row.view)
        } else {
            available.forEach { app ->
                val row = SettingRow(this, "＋  ${app.label}", arrows = false)
                row.value.text = getString(R.string.dock_editor_add_hint)
                row.value.setTextColor(Theme.accent(this))
                row.onStep = { addAppToDock(app, sections) }
                list.addView(row.view)
            }
        }

        val target = focusIndex.coerceIn(0, (list.childCount - 1).coerceAtLeast(0))
        val focusable = (target until list.childCount).map { list.getChildAt(it) }.firstOrNull { it.isFocusable }
            ?: (0 until list.childCount).map { list.getChildAt(it) }.firstOrNull { it.isFocusable }
        focusable?.requestFocus()
    }

    private fun openPinnedMenu(secIndex: Int, pkg: String, label: String, sections: MutableList<Section>) {
        val currentFocusIdx = list.indexOfChild(currentFocus).coerceAtLeast(1)
        val section = sections.getOrNull(secIndex) ?: return
        val visible = section.packages.filter { installedApps.any { a -> a.packageName == it } }
        val visibleIdx = visible.indexOf(pkg)

        val actions = ArrayList<Pair<String, () -> Unit>>()
        if (visibleIdx > 0) {
            actions += getString(R.string.dock_action_move_prev) to {
                swapVisible(section, visible[visibleIdx - 1], pkg)
                repo.saveSections(sections)
                render((currentFocusIdx - 1).coerceAtLeast(1))
            }
        }
        if (visibleIdx in 0 until visible.lastIndex) {
            actions += getString(R.string.dock_action_move_next) to {
                swapVisible(section, pkg, visible[visibleIdx + 1])
                repo.saveSections(sections)
                render(currentFocusIdx + 1)
            }
        }
        if (sections.size > 1) {
            actions += getString(R.string.dock_action_change_section) to {
                Dialogs.pickSection(
                    this, label, sections, secIndex,
                    onPick = { targetSec ->
                        repo.pin(pkg, targetSec)
                        Toast.makeText(this, getString(R.string.pinned_in, label, sections[targetSec].title), Toast.LENGTH_SHORT).show()
                        render(currentFocusIdx)
                    },
                    onNew = {
                        Dialogs.newSection(this) { name ->
                            val updated = repo.sections()
                            updated.forEach { it.packages.remove(pkg) }
                            updated += Section(name, mutableListOf(pkg))
                            repo.saveSections(updated)
                            render(currentFocusIdx)
                        }
                    },
                    onRemove = {
                        repo.unpin(pkg)
                        Toast.makeText(this, getString(R.string.unpinned, label), Toast.LENGTH_SHORT).show()
                        render(currentFocusIdx)
                    },
                )
            }
        }
        actions += getString(R.string.dock_action_remove) to {
            repo.unpin(pkg)
            Toast.makeText(this, getString(R.string.unpinned, label), Toast.LENGTH_SHORT).show()
            render(currentFocusIdx)
        }
        actions += getString(android.R.string.cancel) to { }

        AlertDialog.Builder(this)
            .setTitle(label)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    private fun swapVisible(section: Section, firstPkg: String, secondPkg: String) {
        val a = section.packages.indexOf(firstPkg)
        val b = section.packages.indexOf(secondPkg)
        if (a >= 0 && b >= 0) {
            section.packages[a] = secondPkg
            section.packages[b] = firstPkg
        }
    }

    private fun addAppToDock(app: AppEntry, sections: MutableList<Section>) {
        val currentFocusIdx = list.indexOfChild(currentFocus).coerceAtLeast(1)
        if (sections.size == 1) {
            repo.pin(app.packageName, 0)
            Toast.makeText(this, getString(R.string.pinned_in, app.label, sections[0].title), Toast.LENGTH_SHORT).show()
            render(currentFocusIdx)
            return
        }
        Dialogs.pickSection(
            this, app.label, sections, current = -1,
            onPick = { targetSec ->
                repo.pin(app.packageName, targetSec)
                Toast.makeText(this, getString(R.string.pinned_in, app.label, sections[targetSec].title), Toast.LENGTH_SHORT).show()
                render(currentFocusIdx)
            },
            onNew = {
                Dialogs.newSection(this) { name ->
                    val updated = repo.sections()
                    updated.forEach { it.packages.remove(app.packageName) }
                    updated += Section(name, mutableListOf(app.packageName))
                    repo.saveSections(updated)
                    Toast.makeText(this, getString(R.string.pinned_in, app.label, name), Toast.LENGTH_SHORT).show()
                    render(currentFocusIdx)
                }
            },
            onRemove = { },
        )
    }

    private fun addHeader(title: String) {
        list.addView(
            TextView(this).apply {
                text = title
                textSize = 13f
                letterSpacing = 0.14f
                setTextColor(0x99FFFFFF.toInt())
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            },
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dpi(14f)
                bottomMargin = dpi(4f)
                marginStart = dpi(12f)
            },
        )
    }
}
