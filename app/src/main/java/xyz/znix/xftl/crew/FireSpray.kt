package xyz.znix.xftl.crew

import xyz.znix.xftl.game.InGameState
import xyz.znix.xftl.rendering.Colour
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The little clouds that come out of fire extinguishers.
 *
 * This is only cosmetic, so it's not serialised.
 */
class FireSpray(
    private val game: InGameState,

    /** How fast the clouds move, in pixels per second. */
    private val speed: Float,

    /** How long each cloud lasts, in seconds. */
    private val lifetime: Float
) {
    private class Cloud(var x: Float, var y: Float, val dx: Float, val dy: Float, var timeLeft: Float)

    private val clouds = ArrayList<Cloud>()
    private var spawnTimer = 0f

    val cloudCount: Int get() = clouds.size

    /**
     * Move the clouds, and add new ones at ([x], [y]). They spread around [angle] (in
     * degrees, clockwise from the right), or in every direction if it's null.
     */
    fun update(dt: Float, x: Float, y: Float, angle: Float?) {
        move(dt)

        spawnTimer -= dt
        if (spawnTimer <= 0f) {
            spawnTimer = SPAWN_INTERVAL
            add(x, y, angle, lifetime)
        }
    }

    /** Move the clouds without adding new ones. */
    fun move(dt: Float) {
        for (cloud in clouds) {
            cloud.x += cloud.dx * dt
            cloud.y += cloud.dy * dt
            cloud.timeLeft -= dt
        }
        clouds.removeAll { it.timeLeft < 0f }
    }

    /** Throw up a lot of clouds at once. */
    fun burst(x: Float, y: Float) {
        repeat(BURST_SIZE) {
            add(x, y, null, lifetime * Random.nextFloat())
        }
    }

    private fun add(x: Float, y: Float, angle: Float?, time: Float) {
        if (clouds.size >= MAX_CLOUDS)
            return

        val degrees = if (angle == null) Random.nextFloat() * 360f else angle - 45f + Random.nextFloat() * 90f
        val radians = Math.toRadians(degrees.toDouble())
        clouds += Cloud(
            x + Random.nextFloat() * 4f - 1f, y + Random.nextFloat() * 4f - 1f,
            cos(radians).toFloat() * speed, sin(radians).toFloat() * speed,
            time
        )
    }

    /** Draw the clouds, with their coordinates relative to ([x], [y]). */
    fun draw(x: Float, y: Float) {
        val image = game.getImg("img/people/firefight_cloud.png")
        for (cloud in clouds) {
            val left = x + cloud.x - SIZE / 2f
            val top = y + cloud.y - SIZE / 2f
            image.draw(
                left, top, left + SIZE, top + SIZE,
                0f, 0f, image.width.toFloat(), image.height.toFloat(),
                (cloud.timeLeft * 4f).coerceIn(0f, 1f), Colour.white
            )
        }
    }

    companion object {
        private const val SIZE = 24f
        private const val MAX_CLOUDS = 64
        private const val BURST_SIZE = 50
        private const val SPAWN_INTERVAL = 3f / 16f
    }
}
