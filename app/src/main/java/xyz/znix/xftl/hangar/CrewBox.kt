package xyz.znix.xftl.hangar

import xyz.znix.xftl.Constants
import xyz.znix.xftl.SILFontLoader
import xyz.znix.xftl.crew.CrewBlueprint
import xyz.znix.xftl.crew.CrewPreset
import xyz.znix.xftl.f
import xyz.znix.xftl.rendering.Colour
import xyz.znix.xftl.rendering.Graphics
import xyz.znix.xftl.sys.Input
import xyz.znix.xftl.sys.PlatformSpecific

/**
 * Vanilla's CREW box in the hangar: the ship's starting crew with their
 * names and looks. Clicking a name renames that crewmember; CUSTOMIZE
 * shows arrows to change their look, ACCEPT hides them again. The run
 * starts with this crew (see [SelectShipState.crew]).
 *
 * Vanilla's box is wider; ours fits the space left of the DRONES panel,
 * keeping vanilla's 2x2 grid of 100px slots.
 */
class CrewBox(val state: SelectShipState) {
    private val nameFont = state.getFont("JustinFont10")
    // The same title tab as the hangar's other panels.
    private val titleTab = state.getImg("img/map/side_beaconmap.png")
    private val titleFont = SILFontLoader(state.fontHL2).apply { scale = 2f }
    private val buttonFont = state.getFont("JustinFont8")
    private val arrow = state.getImg("img/customizeUI/button_crewarrow_off.png")
    private val arrowHover = state.getImg("img/customizeUI/button_crewarrow_selected.png")

    private val customizeText = state.translator.translations["crewbox_customize"] ?: "CUSTOMIZE"
    private val acceptText = state.translator.translations["crewbox_accept"] ?: "ACCEPT"
    private val renameText = state.translator.translations["crewbox_rename"] ?: "RENAME"

    /** The slot whose name is being typed, or -1. */
    var editingIndex = -1
        private set
    val editing: Boolean get() = editingIndex != -1

    /** The slot showing its look arrows, or -1. */
    private var customizing = -1

    private enum class Part { NAME, BUTTON, LEFT, RIGHT }

    private var hovered: Pair<Int, Part>? = null

    /** A new ship was chosen: its crew is new too. */
    fun shipChanged() {
        editingIndex = -1
        customizing = -1
    }

    fun draw(g: Graphics) {
        state.windowRenderer.renderWithTitleTab(
            g, titleTab, titleFont,
            FRAME_X, FRAME_Y, FRAME_W, FRAME_H,
            state.translator["hangar_frame_crew"]
        )

        hovered = null
        for (i in 0 until SLOTS) {
            val sx = FRAME_X + SLOT_X + (i % 2) * SLOT_STEP_X
            val sy = FRAME_Y + SLOT_Y + (i / 2) * SLOT_STEP_Y
            val member = state.crew.getOrNull(i)
            if (member == null) {
                drawEmptySlot(g, sx, sy)
            } else {
                drawSlot(g, i, sx, sy, member)
            }
        }
    }

    private fun drawEmptySlot(g: Graphics, sx: Int, sy: Int) {
        g.colour = EMPTY_BORDER
        g.drawRect(sx, sy, SLOT_W - 1, PORTRAIT_H + 1)
        g.drawRect(sx, sy + NAME_Y, SLOT_W - 1, NAME_H - 1)
    }

    private fun drawSlot(g: Graphics, i: Int, sx: Int, sy: Int, member: CrewPreset) {
        val race = state.blueprints[member.race] as? CrewBlueprint

        g.colour = SLOT_WHITE
        g.fillRect(sx, sy, SLOT_W, SLOT_H)
        g.colour = PORTRAIT_BG
        g.fillRect(sx + 2, sy + 1, SLOT_W - 4, PORTRAIT_H)

        if (race != null)
            drawPortrait(race, member.colour, sx + SLOT_W / 2, sy + 1 + PORTRAIT_H / 2, 2)

        // The look arrows, while customizing.
        if (customizing == i && race != null && race.numberOfColours > 1) {
            val ay = sy + 1 + (PORTRAIT_H - arrow.height) / 2
            val lx = sx + 6
            val rx = sx + SLOT_W - 6 - arrow.width
            val leftHover = isHovering(lx - 2, ay - 2, arrow.width + 4, arrow.height + 4)
            val rightHover = isHovering(rx - 2, ay - 2, arrow.width + 4, arrow.height + 4)
            (if (leftHover) arrowHover else arrow).draw(lx, ay)
            // The image points left: draw it mirrored for the right arrow.
            (if (rightHover) arrowHover else arrow).draw(
                rx.f, ay.f, (rx + arrow.width).f, (ay + arrow.height).f,
                arrow.width.f, 0f, 0f, arrow.height.f
            )
            if (leftHover) hovered = i to Part.LEFT
            if (rightHover) hovered = i to Part.RIGHT
        }

        // The name strip.
        val ny = sy + NAME_Y
        val nameHover = isHovering(sx, ny, SLOT_W, NAME_H)
        if (nameHover) hovered = i to Part.NAME
        g.colour = NAME_BG
        g.fillRect(sx + 2, ny, SLOT_W - 4, NAME_H)
        val caret = editingIndex == i && (System.currentTimeMillis() / 500) % 2 == 0L
        val nameColour = if (editingIndex == i || nameHover) Constants.UI_BUTTON_HOVER else SLOT_WHITE
        nameFont.drawStringCentred(sx.f, ny + 11f, SLOT_W.f, member.name + if (caret) "_" else "", nameColour)

        // CUSTOMIZE / ACCEPT.
        val by = sy + BUTTON_Y
        val buttonHover = isHovering(sx, by, SLOT_W, BUTTON_H)
        if (buttonHover) hovered = i to Part.BUTTON
        g.colour = if (buttonHover) Constants.UI_BUTTON_HOVER else SLOT_WHITE
        g.fillRect(sx + 4, by + 1, SLOT_W - 8, BUTTON_H - 2)
        g.colour = NAME_BG
        g.drawRect(sx + 3, by, SLOT_W - 7, BUTTON_H - 1)
        val text = if (customizing == i) acceptText else customizeText
        buttonFont.drawStringCentred(sx.f, by + 12f, SLOT_W.f, text, NAME_BG)
    }

    /** Draws a crewmember's portrait centred on (cx, cy), with their colours. */
    /** A crewmember's standing sprite, centred on (cx, cy): on the ship, and twice as big in the box. */
    fun drawCrew(member: CrewPreset, cx: Int, cy: Int) {
        val race = state.blueprints[member.race] as? CrewBlueprint ?: return
        drawPortrait(race, member.colour, cx, cy, 1)
    }

    private fun drawPortrait(race: CrewBlueprint, colour: Int, cx: Int, cy: Int, scale: Int) {
        val isFemale = colour >= race.baseNumberOfColours && race.baseNumberOfColours > 0
        val effectiveColour = if (isFemale) colour - race.baseNumberOfColours else colour
        val spec = state.animations["${race.name}_portrait"]
        val sheetPath = if (isFemale) "img/people/female_base.png" else spec.sheet.sheetPath
        val sheet = state.getImg(spec.sheet.sheetPath)
        val frame = spec.sheet.getSprite(sheet, spec.x, spec.y)

        val x0 = (cx - frame.width * scale / 2).f
        val y0 = (cy - frame.height * scale / 2).f
        val x1 = x0 + frame.width * scale
        val y1 = y0 + frame.height * scale
        val tx0 = frame.textureOffsetX.f
        val ty0 = frame.textureOffsetY.f
        val tx1 = tx0 + frame.width
        val ty1 = ty0 + frame.height

        state.getImg(sheetPath).draw(x0, y0, x1, y1, tx0, ty0, tx1, ty1, 1f, Colour.white)

        val layers = if (isFemale) race.femaleLayerImageNames else race.layerImageNames
        for ((index, path) in layers.withIndex()) {
            val colours = race.colourFilters[index]
            val filter = colours[effectiveColour % colours.size]
            state.getImg(path).draw(x0, y0, x1, y1, tx0, ty0, tx1, ty1, 1f, filter)
        }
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
            return hovered != null
        }

        val (index, part) = hovered ?: return false
        val member = state.crew.getOrNull(index) ?: return false

        when (part) {
            Part.NAME -> {
                val prompt = PlatformSpecific.INSTANCE.textPrompt
                if (prompt != null) {
                    prompt.ask(renameText, member.name, MAX_LENGTH) { result ->
                        val name = result?.trim()
                        if (!name.isNullOrEmpty())
                            setMember(index) { it.copy(name = name) }
                    }
                } else {
                    editingIndex = index
                    nameBeforeEditing = member.name
                }
            }

            Part.BUTTON -> customizing = if (customizing == index) -1 else index

            Part.LEFT, Part.RIGHT -> {
                val race = state.blueprints[member.race] as? CrewBlueprint ?: return true
                val count = race.numberOfColours
                val step = if (part == Part.LEFT) -1 else 1
                setMember(index) { it.copy(colour = (it.colour + step + count) % count) }
            }
        }
        return true
    }

    private var nameBeforeEditing = ""

    /** Typing, while [editing]. Returns true if the key was used. */
    fun keyPressed(key: Int, c: Char): Boolean {
        if (!editing)
            return false
        val index = editingIndex

        when {
            key == Input.KEY_ENTER || key == Input.KEY_ESCAPE -> finishEditing()
            key == Input.KEY_BACK -> setMember(index) { it.copy(name = it.name.dropLast(1)) }
            c >= ' ' && state.crew[index].name.length < MAX_LENGTH -> setMember(index) { it.copy(name = it.name + c) }
        }
        return true
    }

    private fun finishEditing() {
        val index = editingIndex
        editingIndex = -1
        // An empty name goes back to what it was.
        setMember(index) { it.copy(name = it.name.trim().ifEmpty { nameBeforeEditing }) }
    }

    private fun setMember(index: Int, change: (CrewPreset) -> CrewPreset) {
        val member = state.crew.getOrNull(index) ?: return
        state.crew[index] = change(member)
    }

    companion object {
        /** The longest crew name taken, which fits the name strip. */
        const val MAX_LENGTH = 14

        private const val SLOTS = 4

        // Left of the DRONES panel, as low as it.
        const val FRAME_X = 4
        const val FRAME_Y = 490
        const val FRAME_W = 218
        const val FRAME_H = 222

        // Vanilla 1.6.14's slot: 100x84, a portrait, the name strip and
        // the CUSTOMIZE button.
        private const val SLOT_X = 7
        private const val SLOT_Y = 32
        private const val SLOT_STEP_X = 104
        private const val SLOT_STEP_Y = 92
        private const val SLOT_W = 100
        private const val SLOT_H = 84
        private const val PORTRAIT_H = 43
        private const val NAME_Y = 48
        private const val NAME_H = 14
        private const val BUTTON_Y = 66
        private const val BUTTON_H = 17

        private val SLOT_WHITE = Colour(235, 245, 229)
        private val PORTRAIT_BG = Colour(123, 101, 100)
        private val NAME_BG = Colour(40, 36, 34)
        private val EMPTY_BORDER = Colour(120, 125, 118)
    }
}
