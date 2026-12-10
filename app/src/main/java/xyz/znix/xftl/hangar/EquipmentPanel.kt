package xyz.znix.xftl.hangar

import xyz.znix.xftl.Constants
import xyz.znix.xftl.SILFontLoader
import xyz.znix.xftl.weapons.DroneBlueprint
import xyz.znix.xftl.rendering.Graphics
import xyz.znix.xftl.rendering.TooltipConstants
import xyz.znix.xftl.weapons.AbstractWeaponBlueprint

/**
 * Vanilla's panel across the bottom of the hangar (box_shipequip.png):
 * CREW on the left, WEAPONS over DRONES in the middle and AUGMENTATIONS
 * on the right, showing what the ship starts with. Positions measured
 * against a vanilla 1.6.14 screenshot (Kestrel A). The crew slots are
 * drawn by [CrewBox]; editing the ship brings back the editor's panels.
 */
class EquipmentPanel(private val state: SelectShipState) {
    private val frame = state.getImg("img/customizeUI/box_shipequip.png")
    private val weaponOn = state.getImg("img/upgradeUI/Equipment/box_weapons_on.png")
    private val weaponOff = state.getImg("img/upgradeUI/Equipment/box_weapons_off.png")
    private val droneOn = state.getImg("img/upgradeUI/Equipment/box_drones_on.png")
    private val droneOff = state.getImg("img/upgradeUI/Equipment/box_drones_off.png")
    private val augmentOn = state.getImg("img/upgradeUI/Equipment/box_augment_on.png")
    private val augmentOff = state.getImg("img/upgradeUI/Equipment/box_augment_off.png")

    private val titleFont = SILFontLoader(state.fontHL2).apply { scale = 2f }
    private val noSystemFont = SILFontLoader(state.fontHL2).apply { scale = 3f }
    private val augmentFont = state.getFont("JustinFont10")
    private val tooltipFont = state.getFont("JustinFont11Bold")

    /** What the mouse is over this frame: a title and a description. */
    private var tooltip: Pair<String, String>? = null

    /** Shows [blueprint]'s title and description while the mouse is over the given box. */
    private fun hover(x: Int, y: Int, w: Int, h: Int, blueprint: xyz.znix.xftl.Blueprint?) {
        if (blueprint == null || state.mousePos.x !in x until x + w || state.mousePos.y !in y until y + h)
            return
        tooltip = text(blueprint.title, blueprint.name) to text(blueprint.desc, "")
    }

    private fun text(key: xyz.znix.xftl.GameText?, fallback: String): String =
        key?.let { state.translator[it] } ?: fallback

    /** Another part of the hangar offers a tooltip. */
    fun showTooltip(title: String, text: String) {
        tooltip = title to text
    }

    /**
     * The tooltip for what the mouse is over, in vanilla's tooltip box.
     * Drawn last, over everything; clears it for the next frame.
     */
    fun drawTooltip(g: Graphics) {
        val (title, text) = tooltip ?: return
        tooltip = null
        val lines = ArrayList<String>()
        lines += tooltipFont.wrapString(title, TOOLTIP_WIDTH)
        if (text.isNotEmpty()) {
            lines += ""
            for (paragraph in text.split('\n'))
                lines += if (paragraph.isEmpty()) listOf("") else tooltipFont.wrapString(paragraph, TOOLTIP_WIDTH)
        }
        val height = TooltipConstants.heightOf(lines)
        val width = TooltipConstants.widthOf(lines, tooltipFont)
        val mouse = state.mousePos
        val x = mouse.x.coerceAtMost(state.screenSize.x - 10 - width).coerceAtLeast(10)
        var y = mouse.y + 20
        if (y + height >= state.screenSize.y - 10)
            y = (mouse.y - height - 10).coerceAtLeast(10)
        TooltipConstants.drawTooltip(g, tooltipFont, x, y, width, height, lines)
    }

    fun draw(g: Graphics, ship: EditableShip, editor: ShipEditor) {
        frame.draw(0, FRAME_Y)

        val t = state.translator
        titleFont.drawString(CREW_TITLE_X, TOP_TITLE_Y, t["hangar_frame_crew"], TITLE)
        titleFont.drawString(MIDDLE_TITLE_X, TOP_TITLE_Y, t["equipment_frame_weapons"], TITLE)
        titleFont.drawString(MIDDLE_TITLE_X, DRONE_TITLE_Y, t["equipment_frame_drones"], TITLE)
        titleFont.drawString(AUGMENT_TITLE_X, TOP_TITLE_Y, t["equipment_frame_augments"], TITLE)

        // Weapons: the ship's, then its empty slots.
        for (i in 0 until ship.weaponSlots) {
            val x = SLOT_X + i * SLOT_STEP
            val weapon = ship.weapons.getOrNull(i)?.let { state.blueprints[it] as? AbstractWeaponBlueprint }
            if (weapon == null)
                weaponOff.draw(x, WEAPON_Y)
            else
                BlueprintSelector.drawWeaponCard(g, editor, x, WEAPON_Y, weapon, weaponOn)
            hover(x + 9, WEAPON_Y + 9, weaponOn.width - 9, weaponOn.height - 9, weapon)
        }

        // Drones, or vanilla's SYSTEM NOT INSTALLED.
        val hasDrones = ship.rooms.any { it.system?.type == "drones" && it.system!!.startingPower > 0 }
        if (!hasDrones) {
            noSystemFont.drawStringCentred(
                MIDDLE_LEFT.toFloat(), NO_SYSTEM_Y, (MIDDLE_RIGHT - MIDDLE_LEFT).toFloat(),
                t["equipment_no_system"], Constants.SECTOR_CUTOUT_TEXT
            )
        } else {
            for (i in 0 until ship.droneSlots) {
                val x = SLOT_X + i * SLOT_STEP
                val drone = ship.drones.getOrNull(i)?.let { state.blueprints[it] as? DroneBlueprint }
                if (drone == null)
                    droneOff.draw(x, DRONE_Y)
                else
                    BlueprintSelector.drawDroneCard(g, editor, x, DRONE_Y, drone, droneOn)
                hover(x + 9, DRONE_Y + 9, droneOn.width - 9, droneOn.height - 9, drone)
            }
        }

        // Augmentations, from the ship's blueprint.
        val augments = state.blueprints.getShip(ship.baseBlueprint).initialAugments
        for (i in 0 until AUGMENT_SLOTS) {
            val y = AUGMENT_Y + i * AUGMENT_STEP
            val name = augments.getOrNull(i)
            if (name == null) {
                augmentOff.draw(AUGMENT_X, y)
            } else {
                augmentOn.draw(AUGMENT_X, y)
                val bp = state.blueprints[name] as? xyz.znix.xftl.Blueprint
                val title = bp?.title?.let { state.translator[it] } ?: name
                augmentFont.drawStringCentred(AUGMENT_X.toFloat(), y + 25f, augmentOn.width.toFloat(), title, Constants.SECTOR_CUTOUT_TEXT)
                hover(AUGMENT_X, y, augmentOn.width, augmentOn.height, bp)
            }
        }
    }

    companion object {
        const val FRAME_Y = 484

        private const val CREW_TITLE_X = 18f
        private const val MIDDLE_TITLE_X = 388f
        private const val AUGMENT_TITLE_X = 954f
        private const val TOP_TITLE_Y = 506f
        private const val DRONE_TITLE_Y = 616f

        private const val SLOT_X = 435
        private const val SLOT_STEP = 117
        private const val WEAPON_Y = 514
        private const val DRONE_Y = 624

        private const val MIDDLE_LEFT = 380
        private const val MIDDLE_RIGHT = 943
        private const val NO_SYSTEM_Y = 675f

        private const val AUGMENT_SLOTS = 3
        private const val AUGMENT_X = 988
        private const val AUGMENT_Y = 529
        private const val AUGMENT_STEP = 60

        private val TITLE = Constants.JUMP_DISABLED_TEXT

        // Vanilla's tooltip width with a title.
        private const val TOOLTIP_WIDTH = 350
    }
}
