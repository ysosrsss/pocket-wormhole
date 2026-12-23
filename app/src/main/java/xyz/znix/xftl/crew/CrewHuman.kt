package xyz.znix.xftl.crew

import xyz.znix.xftl.Animations
import xyz.znix.xftl.layout.Room
import xyz.znix.xftl.rendering.Image

class CrewHuman(blueprint: CrewBlueprint, animations: Animations, room: Room, mode: SlotType) :
    LivingCrew(blueprint, animations, room, mode) {

    override fun actionsPerLevel(skill: Skill): Int = skill.humanActionsPerLevel

    override fun drawImage(x0: Float, y0: Float, x1: Float, y1: Float, baseFrame: Image, alpha: Float) {
        // Enemy humans have a white shirt instead of a coloured one.
        val whiteShirt = ownerShip?.isPlayerShip != true

        info.drawImage(x0, y0, x1, y1, baseFrame, alpha, whiteShirt)
    }
}
