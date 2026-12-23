package xyz.znix.xftl.systems

import org.jdom2.Element
import xyz.znix.xftl.AnimationSpec
import xyz.znix.xftl.Animations
import xyz.znix.xftl.Constants.ROOM_SIZE
import xyz.znix.xftl.FTLAnimation
import xyz.znix.xftl.SystemInfo
import xyz.znix.xftl.Translator
import xyz.znix.xftl.VisualRandom
import xyz.znix.xftl.crew.AbstractCrew
import xyz.znix.xftl.crew.LivingCrew
import xyz.znix.xftl.crew.MedbayHealing
import xyz.znix.xftl.game.LoopHandle
import xyz.znix.xftl.game.UIUtils
import xyz.znix.xftl.rendering.Graphics
import xyz.znix.xftl.replaceArg
import xyz.znix.xftl.savegame.ObjectRefs
import xyz.znix.xftl.savegame.RefLoader
import kotlin.math.roundToInt

class Medbay(blueprint: SystemBlueprint) : MainSystem(blueprint) {
    override val sortingType: SortingType get() = SortingType.MEDBAY

    // The soft looped sound FTL plays while crew are being healed.
    private val healingSound by onInit { it.sounds.getLoop("healing") }

    // The red crosses shown on every tile while hacking makes this medbay hurt
    // the crew. They're out of step with each other, as in vanilla.
    private val hurtAnimations: List<FTLAnimation> by lazy {
        val room = room!!
        List(room.width * room.height) {
            HURT_ANIM.startLooping(room.ship.sys).apply { timer = VisualRandom.nextInt(frameCount) * spec.time }
        }
    }

    override fun update(dt: Float) {
        super.update(dt)

        if (isHackActive) {
            for (anim in hurtAnimations)
                anim.update(dt)
        }

        var healthPerSec = when (powerSupplied) {
            0 -> 0f
            else -> 6.4f * speedForLevel(powerSupplied - 1)
        }

        // Hacking hurts the friendly crew, and rather quickly.
        if (isHackActive) {
            healthPerSec = -13f
        }

        val healing = healthPerSec * dt

        for (crew in room!!.crew) {
            // Don't heal drones
            if (crew !is LivingCrew)
                continue

            // Only heal friendly crew
            if (crew.mode == AbstractCrew.SlotType.INTRUDER)
                continue

            // Don't revive dying crewmembers
            if (crew.currentAction == AbstractCrew.Action.DYING)
                continue

            crew.dealDamage(MedbayHealing(-healing))

            // If this crewmember is actually being healed - they're not at
            // full health and the medbay isn't hacking them - show the
            // healing sparkles over them and contribute to the healing
            // sound loop. Like fire, the loop's volume scales with the
            // number of things triggering it.
            if (healthPerSec > 0 && crew.health < crew.maxHealth) {
                crew.markBeingHealed()
                healingSound.continueLoopPlayerOnly(ship)
            }
        }
    }

    override fun drawRoom(g: Graphics) {
        val room = room!!
        if (isHackActive && room.playerHasVision) {
            for ((i, anim) in hurtAnimations.withIndex()) {
                anim.draw(
                    room.offsetX + (i % room.width) * ROOM_SIZE.toFloat(),
                    room.offsetY + (i / room.width) * ROOM_SIZE.toFloat()
                )
            }
        }

        super.drawRoom(g)
    }

    // Nothing to serialise
    override fun saveSystem(elem: Element, refs: ObjectRefs) = Unit
    override fun loadSystem(elem: Element, refs: RefLoader) = Unit

    companion object {
        // Vanilla hardcodes this, it's not in animations.xml. It takes a second to loop.
        private val HURT_ANIM = AnimationSpec(
            Animations.SpriteSheetSpec("img/people/healing_hurt_strip11.png", 32, 32, 352, 32),
            "healing_hurt", 0, 0, 11, 1f / 11
        )

        fun speedForLevel(level: Int): Float {
            return when (level) {
                0 -> 1f
                else -> level * 1.5f
            }
        }

        val INFO: SystemInfo = MedbayInfo
    }
}

private object MedbayInfo : SystemInfo("medbay") {
    override val canBeManned: Boolean get() = false
    override val isComputerObstruction: Boolean get() = true

    override fun create(blueprint: SystemBlueprint) = Medbay(blueprint)

    override fun getLevelName(level: Int, translator: Translator): String {
        val fixedPoint = (Medbay.speedForLevel(level) * 100).roundToInt()
        val speedStr = UIUtils.formatStringFTL(fixedPoint)
        return translator["medbay_healing"].replaceArg(speedStr)
    }
}
