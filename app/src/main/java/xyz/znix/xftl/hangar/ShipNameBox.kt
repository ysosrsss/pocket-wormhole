package xyz.znix.xftl.hangar

import xyz.znix.xftl.Constants
import xyz.znix.xftl.SILFontLoader
import xyz.znix.xftl.f
import xyz.znix.xftl.game.Buttons
import xyz.znix.xftl.rendering.Graphics
import xyz.znix.xftl.sys.Input
import xyz.znix.xftl.sys.PlatformSpecific

/**
 * Vanilla's ship name box at the hangar's top-left: the RENAME button and
 * the ship's name, which the run (and its saves) keeps. On a phone RENAME
 * opens the system keyboard; with a physical keyboard the name is typed
 * straight into the box, Enter or a click finishing it, like vanilla.
 */
class ShipNameBox(val state: SelectShipState) {
    private val frame = state.getImg("img/customizeUI/box_shipname.png")
    private val buttonFont = SILFontLoader(state.fontHL2).apply { scale = 2f }
    private val buttonText = state.translator.translations["ship_rename_button"] ?: "RENAME"

    // Vanilla draws the name in JustinFont10 at twice the size.
    private val nameFont = state.getFont("JustinFont10").apply { scale = 2f }

    /** Typing into the box (no system keyboard to ask). */
    var editing = false
        private set

    private var hoverButton = false
    private var hoverName = false

    /** The mouse is over RENAME or the name, while not typing: vanilla's tooltip_rename. */
    val showsRenameTooltip: Boolean get() = (hoverButton || hoverName) && !editing

    fun draw(g: Graphics) {
        frame.draw(BOX_X, BOX_Y)

        val bx = BOX_X + BUTTON_X
        val by = BOX_Y + BUTTON_Y
        hoverButton = isHovering(bx, by, BUTTON_W, BUTTON_H)
        // Drawn like the hangar's other buttons.
        g.colour = if (hoverButton || editing) Constants.UI_BUTTON_HOVER else Constants.SECTOR_CUTOUT_TEXT
        Buttons.drawRounded(g, bx, by, BUTTON_W, BUTTON_H, 3)
        buttonFont.drawStringCentred(bx.f, by + 18f, BUTTON_W.f, buttonText, Constants.JUMP_DISABLED_TEXT)

        val fx = BOX_X + FIELD_X1
        val fy = BOX_Y + FIELD_Y1
        hoverName = isHovering(fx, fy, FIELD_X2 - FIELD_X1, FIELD_Y2 - FIELD_Y1)

        // A blinking caret while typing.
        val caret = editing && (System.currentTimeMillis() / 500) % 2 == 0L
        val name = state.shipTitle + if (caret) "_" else ""
        val colour = if (editing) Constants.UI_BUTTON_HOVER else Constants.SECTOR_CUTOUT_TEXT
        nameFont.drawStringCentred(fx.f, fy + NAME_BASELINE.f, (FIELD_X2 - FIELD_X1).f, name, colour)
    }

    private fun isHovering(x: Int, y: Int, w: Int, h: Int): Boolean =
        state.mousePos.x in x until x + w && state.mousePos.y in y until y + h

    /** Returns true if the click was used. */
    fun mouseClicked(button: Int): Boolean {
        if (button != Input.MOUSE_LEFT_BUTTON)
            return false

        if (editing) {
            // Clicking anywhere finishes typing.
            finishEditing()
            return hoverButton || hoverName
        }

        if (!hoverButton && !hoverName)
            return false

        val prompt = PlatformSpecific.INSTANCE.textPrompt
        if (prompt != null) {
            prompt.ask(buttonText, state.shipTitle, MAX_LENGTH) {
                if (it != null)
                    state.shipTitle = it.trim().ifEmpty { state.defaultShipTitle() }
            }
        } else {
            editing = true
        }
        return true
    }

    /** Typing, while [editing]. Returns true if the key was used. */
    fun keyPressed(key: Int, c: Char): Boolean {
        if (!editing)
            return false

        when {
            key == Input.KEY_ENTER || key == Input.KEY_ESCAPE -> finishEditing()
            key == Input.KEY_BACK -> state.shipTitle = state.shipTitle.dropLast(1)
            c >= ' ' && state.shipTitle.length < MAX_LENGTH -> state.shipTitle += c
        }
        return true
    }

    private fun finishEditing() {
        editing = false
        // An empty name goes back to the ship's own.
        state.shipTitle = state.shipTitle.trim().ifEmpty { state.defaultShipTitle() }
    }

    companion object {
        /** The longest name vanilla's box takes. */
        const val MAX_LENGTH = 20

        // The box's top-left on the 1280x720 screen and its parts, from a
        // vanilla 1.6.14 screenshot.
        private const val BOX_X = 6
        private const val BOX_Y = 8
        private const val BUTTON_X = 6
        private const val BUTTON_Y = 11
        private const val BUTTON_W = 96
        private const val BUTTON_H = 23
        private const val FIELD_X1 = 110
        private const val FIELD_Y1 = 4
        private const val FIELD_X2 = 436
        private const val FIELD_Y2 = 44
        private const val NAME_BASELINE = 31
    }
}
