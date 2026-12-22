package xyz.znix.xftl.ai

import xyz.znix.xftl.Ship
import xyz.znix.xftl.crew.AbstractCrew
import xyz.znix.xftl.drones.AbstractIndoorsDrone
import xyz.znix.xftl.drones.BoardingDrone
import xyz.znix.xftl.layout.Room

class IntruderCrewAI(private val ship: Ship) {
    private val aiCrew = ArrayList<AbstractCrew>()
    private var hasWorkingDoors: Boolean = false

    fun update() {
        // Update the list of AI-controllable crew
        aiCrew.clear()
        for (crew in ship.crew) {
            if (crew.mode != AbstractCrew.SlotType.INTRUDER)
                continue

            // Boarding drones pick their rooms together with the boarders,
            // as long as they're switched on. Once the ship they're aboard
            // is no longer at war with the ship that deployed them - for
            // example all of its crew were just killed - they stand idle
            // (GitHub issue #50).
            if (crew is AbstractIndoorsDrone.Pawn && (!crew.isActive || !crew.standingShipHostile))
                continue

            if (crew.playerControllable)
                continue

            aiCrew += crew
        }

        if (aiCrew.isEmpty()) {
            return
        }

        // Check if we have any level of doors. If they're not completely
        // broken/ioned, then this prevents crew from moving freely.
        // This is probably a bug in vanilla, being intended to check for
        // blast doors only.
        // As with everything, see doc/crew-ai for more details (this is
        // related to PrioritizeIntruderRoom).
        val doors = ship.doorsSystem
        hasWorkingDoors = doors?.let { it.undamagedEnergy > 0 } ?: false

        // Pick the room the first boarder should attack, and send everyone
        // else there too so they stick together. If someone doesn't fit, they
        // pick another room and lead the rest there.
        var leaderIdx = 0
        while (leaderIdx < aiCrew.size) {
            val leader = aiCrew[leaderIdx]

            // Boarders in sealed-off rooms (the flagship's artillery) can't lead
            if (leader.room.doors.isEmpty()) {
                leaderIdx++
                continue
            }

            val target = pickNextRoom(leader)

            var nextIdx = leaderIdx
            while (nextIdx < aiCrew.size) {
                val crew = aiCrew[nextIdx]

                // If someone is either stationary in, or currently walking
                // towards the target room, we don't have to re-assign them.
                if (currentTarget(crew) != target && !crew.setTargetRoom(target))
                    break

                nextIdx++
            }

            // If the leader couldn't go to the room it picked, neither can the others.
            if (nextIdx == leaderIdx)
                return

            leaderIdx = nextIdx
        }
    }

    private fun currentTarget(crew: AbstractCrew): Room {
        return crew.pathingTarget?.room ?: crew.room
    }

    private fun pickNextRoom(crew: AbstractCrew): Room {
        val currentlyAssigned = currentTarget(crew)

        // For all the rooms, check their priorities and see which ones are
        // more important than the currently assigned tasks. If there's
        // multiple equally-most-important rooms, pick one at random.

        val currentPriority = roomPriority(crew, currentlyAssigned)

        val mostImportant = ArrayList<Room>()
        var mostImportantPriority = 1000

        for (room in ship.rooms) {
            if (room.doors.isEmpty() || !room.anySlotsFree(AbstractCrew.SlotType.INTRUDER, crew))
                continue

            val priority = roomPriority(crew, room)

            // Ignore tasks less or equally important as the one
            // we have assigned now.
            if (priority >= currentPriority)
                continue

            // If this is the first more-important room we've found, select it.
            if (mostImportant.isEmpty()) {
                mostImportant += room
                mostImportantPriority = priority
                continue
            }

            // Otherwise, check if this room is more important than the
            // current best. If it's a tie, add it to the list too, as we'll
            // pick one at random at the end.
            if (mostImportantPriority < priority) {
                continue
            }

            if (priority < mostImportantPriority) {
                mostImportant.clear()
                mostImportantPriority = priority
            }

            mostImportant += room
        }

        if (mostImportant.isEmpty()) {
            // Nothing is more important than the current task
            return currentlyAssigned
        }

        // If the tasks tie with the current task, then keep it to avoid
        // constantly switching tasks.
        if (mostImportantPriority >= currentPriority) {
            return currentlyAssigned
        }

        // If there's one or more rooms that are more important than the
        // current one, then pick one at random.
        return mostImportant.random()
    }

    private fun roomPriority(crew: AbstractCrew, room: Room): Int {
        // See CrewAI::PrioritizeIntruderRoom in doc/crew-ai

        val hasEnemies = room.crew.any { it.mode == AbstractCrew.SlotType.CREW }

        // Note that hasWorkingDoors is true for level 1 doors, which
        // is likely a bug in vanilla.
        if (crew.canFight && room == crew.room && hasWorkingDoors && hasEnemies) {
            return -10
        }

        val hasFireDanger = crew.fireDamageMult > 0f && room.fires.any { it != null }
        val hasAirDanger = crew.suffocationMultiplier > 0f && room.oxygen < 0.1f

        var priority = 0

        if (hasFireDanger)
            priority += 100
        if (hasAirDanger)
            priority += 70

        // Slightly prefer rooms the whole boarding party fills exactly
        if (aiCrew.size != room.width * room.height) {
            priority += 5
        }

        // Prefer adjacent rooms
        if (crew.room != room && !crew.room.connectedTo(room)) {
            priority += 10
        }

        // Ion intruders move on after each pulse
        if (((crew as? AbstractIndoorsDrone.Pawn)?.drone as? BoardingDrone)?.lastIonisedRoom == room) {
            priority += 100
        }

        // Strongly prefer rooms with a system we can attack
        if (room.system?.broken != false) {
            priority += 20
        }

        return priority
    }
}
