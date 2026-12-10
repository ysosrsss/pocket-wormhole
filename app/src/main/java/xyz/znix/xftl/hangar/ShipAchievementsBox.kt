package xyz.znix.xftl.hangar

import xyz.znix.xftl.Constants
import xyz.znix.xftl.f
import xyz.znix.xftl.game.Achievement
import xyz.znix.xftl.game.Buttons
import xyz.znix.xftl.game.Difficulty
import xyz.znix.xftl.game.ShipFamily
import xyz.znix.xftl.rendering.Colour
import xyz.znix.xftl.rendering.Graphics
import xyz.znix.xftl.vanillasave.VanillaProfile

/**
 * Vanilla's ship achievements box, below the ship selector: the current
 * ship's three achievements (locked ones darkened with a padlock), under
 * "Complete 2 for Layout B", and the victory trophy beside them, lit once
 * the Flagship has been beaten with any of the ship's layouts. Hovering
 * one describes it in the info panel. Measured against vanilla 1.6.14.
 */
class ShipAchievementsBox(val state: SelectShipState) {
    private val frame = state.getImg("img/customizeUI/box_shipach.png")
    private val lockIcon = state.getImg("img/customizeUI/box_lock_on.png")
    private val victoryOn = state.getImg("img/achievements/S_V_on.png")
    private val victoryOff = state.getImg("img/achievements/S_V_off.png")

    private val titleFont = state.getFont("JustinFont12Bold")
    private val infoTitleFont = state.getFont("JustinFont12Bold")
    private val infoFont = state.getFont("JustinFont10")

    private var family: ShipFamily? = null
    private var achievements: List<Achievement> = emptyList()
    private var victory = false

    /** Called when another ship is shown. */
    fun shipChanged(family: ShipFamily?) {
        this.family = family
        achievements = family?.achievements?.mapNotNull { state.achievementTable.achievements[it] } ?: emptyList()
        victory = family != null && hasVictory(family)
    }

    private fun hasVictory(family: ShipFamily): Boolean {
        val profile = state.profile
        if (profile.runs.any { it.victory && it.shipId in family.ships })
            return true

        // Victories brought in from FTL on a computer.
        val bytes = profile.vanillaProfile ?: return false
        val imported = try {
            VanillaProfile.parse(bytes)
        } catch (e: Exception) {
            return false
        }
        return imported.achievements.any { it.id == family.ships[0] + "_VICTORY" }
    }

    fun draw(g: Graphics) {
        // Modded ships outside the families have no achievements.
        if (family == null || achievements.isEmpty())
            return

        frame.draw(BOX_X, BOX_Y)

        val title = text("hangar_achievements_title", "Complete 2 for Layout B")
        titleFont.drawStringCentred(BOX_X + TITLE_X1.f, BOX_Y + TITLE_Y.f, (TITLE_X2 - TITLE_X1).f, title, Constants.SECTOR_CUTOUT_TEXT)

        var hovered: Pair<String, String>? = null

        for ((i, ach) in achievements.take(3).withIndex()) {
            val x = BOX_X + SLOT_X + i * SLOT_STEP
            val y = BOX_Y + SLOT_Y
            state.getImg(ach.img).draw(x, y)

            val unlocked = state.profile.getAchievement(ach)
            if (unlocked == null) {
                g.colour = LOCKED_DIM
                g.fillRect(x, y, SLOT_SIZE, SLOT_SIZE)
                lockIcon.draw(x + (SLOT_SIZE - lockIcon.width) / 2, y + (SLOT_SIZE - lockIcon.height) / 2)
            }

            val hovering = isHovering(x, y, SLOT_SIZE, SLOT_SIZE)
            g.colour = if (hovering) Constants.ACHIEVEMENT_OUTLINE_HIGHLIGHT else Constants.ACHIEVEMENT_OUTLINE
            outline(g, x, y, SLOT_SIZE, SLOT_SIZE)
            if (hovering) {
                val status = when (unlocked) {
                    null -> ""
                    else -> "\n\n" + when (unlocked.difficulty) {
                        Difficulty.EASY -> text("ach_easy", "Unlocked on EASY")
                        Difficulty.NORMAL -> text("ach_normal", "Unlocked on NORMAL")
                        Difficulty.HARD -> text("ach_hard", "Unlocked on HARD")
                    }
                }
                hovered = Pair(state.translator[ach.name], state.translator[ach.desc] + status)
            }
        }

        val vx = BOX_X + VICTORY_X
        val vy = BOX_Y + VICTORY_Y
        (if (victory) victoryOn else victoryOff).draw(vx, vy)
        if (isHovering(vx, vy, victoryOn.width, victoryOn.height)) {
            g.colour = Constants.ACHIEVEMENT_OUTLINE_HIGHLIGHT
            outline(g, vx, vy, victoryOn.width, victoryOn.height)
            val shipClass = state.shipClassName(family!!)
            hovered = Pair(
                text("victory_ach_title", "\\1 Victory").replace("\\1", shipClass),
                text("victory_ach", "Defeat the Flagship with any layout of the \\1").replace("\\1", shipClass)
            )
        }

        hovered?.let { (title, body) -> drawInfo(g, title, body) }
    }

    private fun isHovering(x: Int, y: Int, w: Int, h: Int): Boolean =
        state.mousePos.x in x until x + w && state.mousePos.y in y until y + h

    private fun outline(g: Graphics, x: Int, y: Int, w: Int, h: Int) {
        g.drawRect(x, y, w - 1, h - 1)
        g.drawRect(x + 1, y + 1, w - 3, h - 3)
    }

    /** The same info panel as the Advanced Edition box's descriptions. */
    private fun drawInfo(g: Graphics, title: String, body: String) {
        val lines = body.split('\n').flatMap { if (it.isEmpty()) listOf("") else infoFont.wrapString(it, INFO_W - 20) }
        val height = 40 + lines.size * infoFont.lineSpacing + 10
        g.colour = Constants.SECTOR_CUTOUT_TEXT
        Buttons.drawRounded(g, INFO_X - 2, INFO_Y - 2, INFO_W + 4, height + 4, 6)
        g.colour = INFO_BACKGROUND
        Buttons.drawRounded(g, INFO_X, INFO_Y, INFO_W, height, 5)

        infoTitleFont.drawString(INFO_X + 10f, INFO_Y + 24f, title, Constants.SECTOR_CUTOUT_TEXT)
        for ((i, line) in lines.withIndex()) {
            infoFont.drawString(INFO_X + 10f, INFO_Y + 46f + i * infoFont.lineSpacing, line, Constants.SECTOR_CUTOUT_TEXT)
        }
    }

    private fun text(key: String, fallback: String): String = state.translator.translations[key] ?: fallback

    companion object {
        // The box's top-left on the 1280x720 screen, and the parts inside
        // box_shipach.png, from a vanilla 1.6.14 screenshot.
        private const val BOX_X = -1
        private const val BOX_Y = 355
        private const val TITLE_X1 = 12
        private const val TITLE_X2 = 236
        private const val TITLE_Y = 31
        private const val SLOT_X = 22
        private const val SLOT_Y = 48
        private const val SLOT_STEP = 70
        private const val SLOT_SIZE = 64
        private const val VICTORY_X = 246
        private const val VICTORY_Y = 81

        private const val INFO_X = 945
        private const val INFO_Y = 127
        private const val INFO_W = 328

        private val LOCKED_DIM = Colour(0, 0, 0, 170)
        private val INFO_BACKGROUND = Colour(113, 92, 92, 240)
    }
}
