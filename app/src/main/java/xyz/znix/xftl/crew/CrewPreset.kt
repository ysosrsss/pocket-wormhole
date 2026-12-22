package xyz.znix.xftl.crew

import kotlin.random.Random

/**
 * A starting crewmember picked in the hangar: their race, name and look
 * (the colour index, which for humans also sets male/female). The run
 * creates its starting crew from these, so names given in the hangar's
 * CREW box carry into the game.
 */
data class CrewPreset(val race: String, val name: String, val colour: Int) {
    companion object {
        /** A random name and look, like vanilla's starting crew. Avoids the names in [used]. */
        @JvmStatic
        fun random(
            race: CrewBlueprint, names: CrewNameManager, used: Set<String>, rand: Random = Random.Default
        ): CrewPreset {
            val name = names.pickName(used, rand)
            val isMale = when {
                race.name != "human" -> null // Aliens all look the same
                else -> !names.isFemaleName(name)
            }
            val colour: Int = when {
                race.numberOfColours == 0 -> 0

                // For humans, make sure we set the crew's visual gender to match their name.
                isMale == true -> rand.nextInt(race.baseNumberOfColours)
                isMale == false -> rand.nextInt(race.baseNumberOfColours) + race.baseNumberOfColours

                else -> rand.nextInt(race.numberOfColours) // Aliens
            }

            return CrewPreset(race.name, name, colour)
        }
    }
}
