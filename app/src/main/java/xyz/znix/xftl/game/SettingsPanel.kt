package xyz.znix.xftl.game

import xyz.znix.xftl.Constants
import xyz.znix.xftl.SILFontLoader
import xyz.znix.xftl.Translator
import xyz.znix.xftl.f
import xyz.znix.xftl.rendering.Colour
import xyz.znix.xftl.rendering.Graphics
import xyz.znix.xftl.sys.AndroidPlatform
import xyz.znix.xftl.sys.PlatformSpecific
import kotlin.math.roundToInt

/** The same application settings on the title screen and in the pause menu. */
class SettingsPanel(
    private val titleFont: SILFontLoader,
    private val textFont: SILFontLoader,
    private val buttonFont: SILFontLoader,
    private val profile: SaveProfile,
    private val keybinds: (() -> Unit)? = null,
    private val translator: Translator,
    private val close: () -> Unit
) {
    private enum class Tab(val key: String) {
        SOUND("xftl_settings_tab_sound"),
        GAMEPLAY("xftl_settings_tab_gameplay"),
        LANG("xftl_settings_tab_language"),
        SAVES("xftl_settings_tab_saves"),
        APP("xftl_settings_tab_app")
    }
    private class Hit(val x: Int, val y: Int, val w: Int, val h: Int, val draggable: Boolean = false, val action: (Int) -> Unit)
    private val hits = ArrayList<Hit>() // List of clickable UI elements
    private var dragging: ((Int) -> Unit)? = null // Volume slider being interacted with
    private var tab = Tab.SOUND
    private var details: Pair<String, String>? = null
    private var firstLine = 0
    private var status: String? = null
    private val lineHeight = (textFont.lineSpacing * textFont.scale).roundToInt() + 2

    // Language names stay in their own language, so they aren't translated.
    private val LANGUAGES = listOf(
        LanguageMap("en", "English"),
        LanguageMap("de", "Deutsch"),
        LanguageMap("es", "Español"),
        LanguageMap("fr", "Français"),
        LanguageMap("it", "Italiano"),
        LanguageMap("pl", "Polski"),
        LanguageMap("pt", "Português"),
        LanguageMap("ru", "Русский"),
    )
    // Missing font
    //        LanguageMap("ja", "Japanese"),
    //        LanguageMap("zh", "Chinese"),

    /** Look up a translated string. */
    private fun t(key: String): String = translator[key]

    /** Look up a translated string with one argument, substituted for `\1` in the XML. */
    private fun t(key: String, arg: String): String = translator[key].replace("\\1", arg)

    fun draw(g: Graphics, mouseX: Int, mouseY: Int) {
        hits.clear()
        g.colour = Colour(0, 0, 0, 160)
        g.fillRect(0, 0, 1280, 720)
        g.colour = Constants.SECTOR_CUTOUT_TEXT
        Buttons.drawRounded(g, X - 2, Y - 2, W + 4, H + 4, 7)
        g.colour = BACKGROUND
        Buttons.drawRounded(g, X, Y, W, H, 6)
        details?.let {
            drawDetails(g, mouseX, mouseY, it)
            return
        }
        titleFont.drawString(X + 24f, Y + 35f, t("xftl_settings_title"), Constants.SECTOR_CUTOUT_TEXT)
        //X + 24 + i * 190, Y + 55,
        for ((i, item) in Tab.values().withIndex()) {
            button(g, mouseX, mouseY, X + 24 + i * 150, Y + 55, 150, 38, t(item.key), tab == item) {
                tab = item
                status = null
            }
        }
        when (tab) {
            Tab.SOUND -> {
                volume(g, mouseX, mouseY, CONTENT_Y, t("xftl_settings_sound_effects"), profile.soundVolume) {
                    profile.soundVolume = it
                    profile.markDirty()
                }
                volume(g, mouseX, mouseY, CONTENT_Y + 88, t("xftl_settings_music"), profile.musicVolume) {
                    profile.musicVolume = it
                    profile.markDirty()
                }
            }
            Tab.GAMEPLAY -> {
                if (PlatformSpecific.INSTANCE.isTouchUi) {
                    label(t("xftl_settings_touch_autopause"), CONTENT_Y)
                    toggle(g, mouseX, mouseY, CONTENT_Y - 24, profile.touchAutoPause) {
                        profile.touchAutoPause = !profile.touchAutoPause
                    }
                    paragraph(t("xftl_settings_touch_autopause_desc"), CONTENT_Y + 32)
                } else if (keybinds != null) {
                    label(t("xftl_settings_keyboard"), CONTENT_Y)
                    button(g, mouseX, mouseY, RIGHT - 200, CONTENT_Y - 24, 200, 36, t("xftl_settings_configure")) {
                        keybinds.invoke()
                    }
                }
                val y = CONTENT_Y + 120
                label(t("xftl_settings_speed_button"), y)
                toggle(g, mouseX, mouseY, y - 24, profile.gameSpeedButton) {
                    profile.gameSpeedButton = !profile.gameSpeedButton
                }
                paragraph(t("xftl_settings_speed_button_desc"), y + 32)
                label(t("xftl_settings_speed_max"), y + 90)
                button(g, mouseX, mouseY, RIGHT - 110, y + 66, 110, 36, "${profile.gameSpeedMax}x",
                    enabled = profile.gameSpeedButton) {
                    val limits = MainGame.GAME_SPEED_LIMITS
                    val i = limits.indexOf(profile.gameSpeedMax)
                    profile.gameSpeedMax = limits[(i + 1) % limits.size]
                }
                button(g, mouseX, mouseY, X + 24, y + 125, 200, 34, t("xftl_settings_about_speed")) {
                    showDetails(t("xftl_settings_speed_title"), t("xftl_settings_speed_text"))
                }
            }
            Tab.LANG -> {
                for ((i, lang) in LANGUAGES.withIndex()) {
                    val col = i % 2
                    val row = i / 2
                    button(g, mouseX, mouseY,
                        X + 24 + col * 380, CONTENT_Y - 24 + row * 46, 360, 38,
                        lang.label, selected = profile.language == lang.code) {
                        profile.language = lang.code
                        profile.markDirty()
                        status = t("xftl_settings_restart_apply")
                    }
                }
            }
            Tab.SAVES -> {
                val sync = PlatformSpecific.INSTANCE.saveSync
                if (sync != null) {
                    label(t("xftl_settings_pc_saves"), CONTENT_Y)
                    button(g, mouseX, mouseY, RIGHT - 150, CONTENT_Y - 24, 150, 36,
                        if (sync.enabled) t("xftl_settings_manage") else t("xftl_settings_set_up")) {
                        sync.showSettings()
                    }
                    paragraph(t("xftl_settings_pc_saves_desc"), CONTENT_Y + 40)
                }
                paragraph(t("xftl_settings_manual_saves_desc"), CONTENT_Y + 160)
            }
            Tab.APP -> {
                val updates = PlatformSpecific.INSTANCE.updates
                if (updates != null) {
                    label(t("xftl_settings_updates_title"), CONTENT_Y)
                    toggle(g, mouseX, mouseY, CONTENT_Y - 24, updates.enabled) { updates.enabled = !updates.enabled }
                    paragraph(t("xftl_settings_updates_desc"), CONTENT_Y + 32)
                    button(g, mouseX, mouseY, X + 24, CONTENT_Y + 62, 180, 36, t("xftl_settings_check_now")) {
                        updates.checkNow()
                    }
                    button(g, mouseX, mouseY, X + 216, CONTENT_Y + 62, 250, 36, t("xftl_settings_about_updates")) {
                        showDetails(t("xftl_settings_app_updates_title"), t("xftl_settings_updates_text"))
                    }
                }
                if (PlatformSpecific.INSTANCE.saveTransfer != null) {
                    label(t("xftl_settings_session_logs"), CONTENT_Y + 172)
                    button(g, mouseX, mouseY, RIGHT - 180, CONTENT_Y + 148, 180, 36, t("xftl_settings_send_log")) {
                        exportLogs()
                    }
                    paragraph(t("xftl_settings_send_log_desc"), CONTENT_Y + 204)
                }
            }
        }
        status?.let { paragraph(it, Y + H - 78) }
        button(g, mouseX, mouseY, RIGHT - 150, Y + H - 50, 150, 34, t("xftl_settings_close")) { escapePressed() }
    }

    private fun label(text: String, y: Int) {
        textFont.drawString(X + 24f, y.f, text, Constants.SECTOR_CUTOUT_TEXT)
    }

    private fun paragraph(text: String, y: Int) {
        for ((i, line) in textFont.wrapString(text, W - 48).withIndex()) {
            textFont.drawString(X + 24f, y + i * lineHeight.f, line, MUTED)
        }
    }

    private fun volume(g: Graphics, mouseX: Int, mouseY: Int, y: Int, name: String, value: Float, set: (Float) -> Unit) {
        label(name, y)
        val x = X + 260
        val width = 360
        val top = y - 24
        val hovering = mouseX in x until x + width && mouseY in top until top + 40
        g.colour = if (hovering) Constants.UI_BUTTON_HOVER else Constants.SECTOR_CUTOUT_TEXT
        g.drawRect(x, top, width, 36)
        g.fillRect(x + 5, top + 15, width - 10, 6)
        val handleX = x + 5 + ((width - 25) * value).roundToInt()
        g.fillRect(handleX, top + 5, 15, 26)
        textFont.drawString(x + width + 20f, y.f, "${(value * 100).roundToInt()}%", Constants.SECTOR_CUTOUT_TEXT)
        hits += Hit(x, top, width, 40, true) { px -> set(((px - x - 12.5f) / (width - 25)).coerceIn(0f, 1f)) }
    }

    private fun toggle(g: Graphics, mouseX: Int, mouseY: Int, y: Int, on: Boolean, action: () -> Unit) {
        button(g, mouseX, mouseY, RIGHT - 110, y, 110, 36,
            if (on) t("xftl_settings_on") else t("xftl_settings_off"), on, action = action)
    }

    private fun button(
        g: Graphics, mouseX: Int, mouseY: Int, x: Int, y: Int, w: Int, h: Int,
        text: String, selected: Boolean = false, enabled: Boolean = true, action: () -> Unit
    ) {
        val hovering = enabled && mouseX in x until x + w && mouseY in y until y + h
        g.colour = if (enabled) Constants.SECTOR_CUTOUT_TEXT else MUTED
        Buttons.drawRounded(g, x, y, w, h, 4)
        g.colour = when {
            selected -> Constants.UI_BUTTON_HOVER
            hovering -> HOVER
            else -> BACKGROUND
        }
        Buttons.drawRounded(g, x + 2, y + 2, w - 4, h - 4, 3)
        val colour = when {
            !enabled -> MUTED
            selected -> Constants.JUMP_DISABLED_TEXT
            hovering -> Constants.UI_BUTTON_HOVER
            else -> Constants.SECTOR_CUTOUT_TEXT
        }
        val baseline = y + h / 2f + buttonFont.baselineToTop * buttonFont.scale / 2f
        buttonFont.drawStringCentred(x.f, baseline, w.f, text, colour)
        if (enabled) hits += Hit(x, y, w, h) { action() }
    }

    private fun showDetails(title: String, text: String) {
        details = title to text
        firstLine = 0
    }

    private fun drawDetails(g: Graphics, mouseX: Int, mouseY: Int, info: Pair<String, String>) {
        titleFont.drawString(X + 24f, Y + 35f, info.first, Constants.SECTOR_CUTOUT_TEXT)
        val lines = textFont.wrapString(info.second, W - 48)
        val firstBaseline = Y + 82
        val lastBaseline = Y + H - 76
        val visible = ((lastBaseline - firstBaseline) / lineHeight + 1).coerceAtLeast(1)
        for (i in 0 until visible) {
            val line = lines.getOrNull(firstLine + i) ?: break
            textFont.drawString(X + 24f, firstBaseline.f + i * lineHeight, line, Constants.SECTOR_CUTOUT_TEXT)
        }
        if (lines.size > visible) {
            button(g, mouseX, mouseY, X + 24, Y + H - 50, 100, 34, t("xftl_settings_up"), enabled = firstLine > 0) {
                firstLine = (firstLine - visible).coerceAtLeast(0)
            }
            button(g, mouseX, mouseY, X + 136, Y + H - 50, 100, 34, t("xftl_settings_down"),
                enabled = firstLine + visible < lines.size) {
                firstLine += visible
            }
        }
        button(g, mouseX, mouseY, RIGHT - 150, Y + H - 50, 150, 34, t("xftl_settings_back")) { escapePressed() }
    }

    private fun exportLogs() {
        val transfer = PlatformSpecific.INSTANCE.saveTransfer ?: return
        val logs = java.io.File(AndroidPlatform.baseDir.toString())
            .listFiles { f -> f.name.startsWith("log-session-") }?.sortedBy { it.name }?.takeLast(3) ?: emptyList()
        if (logs.isEmpty()) {
            status = t("xftl_settings_no_logs")
            return
        }
        val out = StringBuilder()
        for (log in logs) {
            val text = log.readText()
            out.append("===== ").append(log.name).append('\n')
            out.append(text.takeLast(300_000)).append('\n')
        }
        transfer.exportFile(out.toString().toByteArray(), "pw-test-logs.txt")
        status = t("xftl_settings_saving_logs", logs.size.toString())
    }

    fun mouseClicked(x: Int, y: Int) {
        val hit = hits.firstOrNull { x in it.x until it.x + it.w && y in it.y until it.y + it.h } ?: return
        try {
            hit.action(x)
            // A tab / detail / close may have replaced the screen. Discard its old hit areas.
            hits.clear()
        } catch (e: Exception) {
            status = t("xftl_settings_error", e.message ?: "")
        }
    }

    // Volume slider functionality


    fun mousePressed(x: Int, y: Int) {
        val hit = hits.firstOrNull { x in it.x until it.x + it.w && y in it.y until it.y + it.h } ?: return
        if (hit.draggable) { dragging = hit.action; hit.action(x) }
    }
    fun mouseDragged(x: Int) { dragging?.invoke(x) }
    fun mouseReleased() { dragging = null }


    fun escapePressed() {
        hits.clear()
        if (details != null) details = null else close()
    }

    companion object {
        private const val W = 800
        private const val H = 540
        private const val X = (1280 - W) / 2
        private const val Y = (720 - H) / 2
        private const val RIGHT = X + W - 24
        private const val CONTENT_Y = Y + 150
        private val BACKGROUND = Colour(32, 46, 51, 250)
        private val HOVER = Colour(55, 78, 86, 255)
        private val MUTED = Colour(205, 216, 212)
    }
}