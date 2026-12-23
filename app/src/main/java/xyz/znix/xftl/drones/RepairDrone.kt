package xyz.znix.xftl.drones

import xyz.znix.xftl.Ship
import xyz.znix.xftl.ai.AIUtils
import xyz.znix.xftl.crew.AbstractCrew
import xyz.znix.xftl.layout.FireInstance
import xyz.znix.xftl.layout.Room
import xyz.znix.xftl.systems.Drones
import xyz.znix.xftl.weapons.DroneBlueprint

class RepairDrone(type: DroneBlueprint) : AbstractIndoorsDrone(type) {
    override val occupancySlotType get() = AbstractCrew.SlotType.CREW

    override val pawnCodename: String get() = "repair"

    override fun init(ownerShip: Ship) {
        super.init(ownerShip)
        val dronesRoom = ownerShip.rooms.find { it.system is Drones }
        requireNotNull(dronesRoom) { "Owner ship '${ownerShip.name}' spawned a ship repair drone without a drones system" }

        // Don't spawn in a pawn if that's already been done by deserialisation.
        if (pawn == null) {
            spawn(dronesRoom)
        }
    }

    override fun updatePawn(dt: Float) {
        val pawn = this.pawn!!

        // Finish what we're doing before looking for something else.
        if (pawn.pathingTarget != null || !pawn.currentAction.isIdle)
            return

        // Like the crew do, put out fires first, then patch breaches and
        // repair systems - except that shields always come first, and so does
        // oxygen when it's low. If a room is full, go to the next one.
        val jobs = ArrayList<Pair<Int, Room>>()
        for (room in ship.rooms) {
            if (room.fires.any { it != null } && room.oxygen > FireInstance.OXYGEN_CUTOFF)
                jobs += Pair(AIUtils.firePriority(room), room)
            if (room.breaches.any { it != null })
                jobs += Pair(AIUtils.breachPriority(room), room)

            val system = room.system
            if (system != null && system.damaged)
                jobs += Pair(AIUtils.repairPriority(system), room)
        }
        jobs.sortBy { it.first }

        if (jobs.any { pawn.setTargetRoom(it.second) })
            return

        // Nothing to do: go back to the drone bay.
        val home = ship.drones?.room ?: return
        if (pawn.room != home)
            pawn.setTargetRoom(home)
    }

    override fun drawPawn() {
        // TODO the green glow over the drone when it's powered on - that comes from the layer1 image
    }

    override fun makePawn(room: Room): Pawn = RepairPawn(room)

    private inner class RepairPawn(room: Room) : AbstractIndoorsDrone.Pawn(room) {
        override val canRepair: Boolean get() = true
        override val repairSpeed: Float get() = 2f
        override val maxHealth: Float get() = 25f
    }
}
