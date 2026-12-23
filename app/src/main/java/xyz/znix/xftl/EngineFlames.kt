package xyz.znix.xftl

import xyz.znix.xftl.math.ConstPoint
import xyz.znix.xftl.math.IPoint
import xyz.znix.xftl.rendering.Colour
import xyz.znix.xftl.rendering.Image

/**
 * The flickering flames drawn over the engine nozzles of a ship.
 *
 * Vanilla hardcodes which ships have them and where they go, there's
 * nothing about them in the blueprint or layout files.
 */
class EngineFlames private constructor(sheet: Image, private val positions: List<ConstPoint>) {
    private val frames: List<Image> = (0 until FRAME_COUNT).map {
        sheet.getSubImage(it * FRAME_WIDTH, 0, FRAME_WIDTH, FRAME_HEIGHT)
    }

    private var timer: Float = 0f

    fun update(dt: Float) {
        timer = (timer + dt) % LOOP_TIME
    }

    /** Draw the flames, for a hull image whose top-left corner is at [hullPos]. */
    fun draw(hullPos: IPoint, alpha: Float) {
        val frame = (timer / LOOP_TIME * FRAME_COUNT).toInt().coerceIn(frames.indices)
        val filter = Colour(1f, 1f, 1f, alpha)

        for (pos in positions) {
            frames[frame].draw((hullPos.x + pos.x).f, (hullPos.y + pos.y).f, filter)
        }
    }

    companion object {
        private const val FRAME_COUNT = 4
        private const val FRAME_WIDTH = 22
        private const val FRAME_HEIGHT = 70

        private const val LOOP_TIME = 0.5f

        // These are relative to the top-left of the hull image.
        private val KESTREL_POSITIONS = listOf(ConstPoint(60, 39), ConstPoint(60, 305))
        private val FED_CRUISER_POSITIONS = listOf(ConstPoint(17, 44), ConstPoint(17, 285))

        fun forShip(ship: Ship): EngineFlames? {
            if (!ship.isPlayerShip)
                return null

            val positions = when (ship.type.layout) {
                "kestral", "kestral_2", "kestral_3" -> KESTREL_POSITIONS
                "fed_cruiser", "fed_cruiser_2", "fed_cruiser_3" -> FED_CRUISER_POSITIONS
                else -> return null
            }

            val sheet = ship.sys.getImg("img/effects/thrusters_on.png")
            return EngineFlames(sheet, positions)
        }
    }
}
