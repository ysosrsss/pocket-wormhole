package xyz.znix.xftl.hangar

import xyz.znix.xftl.rendering.Colour
import xyz.znix.xftl.rendering.Graphics
import xyz.znix.xftl.systems.SystemBlueprint

/**
 * Vanilla's row of system boxes under the ship in the hangar: each system
 * the ship starts with, its icon and a green bar per starting level. Main
 * systems come first, in vanilla's system order, then the subsystems.
 * Positions measured against a vanilla 1.6.14 screenshot (Kestrel A).
 */
class SystemBars(private val state: SelectShipState) {
    private val box = state.getImg("img/customizeUI/box_system_on.png")

    fun draw(g: Graphics, ship: EditableShip) {
        val systems = ship.rooms.mapNotNull { it.system }
            .filter { it.startingPower > 0 }
            .sortedBy { ORDER.indexOf(it.type).let { i -> if (i == -1) ORDER.size else i } }

        for ((i, system) in systems.withIndex()) {
            val x = FIRST_X + i * STEP
            box.draw(x, BOX_Y)

            val bp = state.blueprints.blueprints[system.type] as? SystemBlueprint ?: continue
            val icon = state.getImgOrNull(bp.onIconPath)
            val centreX = x + box.width / 2
            icon?.draw(centreX - icon.width / 2, ICON_CENTRE_Y - icon.height / 2)

            g.colour = BAR
            for (level in 0 until system.startingPower) {
                val barY = LOWEST_BAR_Y - level * BAR_STEP
                g.fillRect(centreX - BAR_W / 2, barY, BAR_W, BAR_H)
            }
        }
    }

    companion object {
        private const val FIRST_X = 373
        private const val STEP = 38
        private const val BOX_Y = 381
        private const val ICON_CENTRE_Y = 457
        private const val LOWEST_BAR_Y = 433
        private const val BAR_STEP = 8
        private const val BAR_W = 16
        private const val BAR_H = 6

        private val BAR = Colour(100, 255, 100)

        /** Vanilla's system order: main systems by id, then the subsystems. */
        private val ORDER = listOf(
            "shields", "engines", "oxygen", "weapons", "drones", "medbay", "clonebay",
            "teleporter", "cloaking", "artillery", "mind", "hacking",
            "pilot", "sensors", "doors", "battery",
        )
    }
}
