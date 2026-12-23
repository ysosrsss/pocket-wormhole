package xyz.znix.xftl.game

import xyz.znix.xftl.AbstractSystem
import xyz.znix.xftl.crew.AbstractCrew
import xyz.znix.xftl.crew.Skill
import xyz.znix.xftl.rendering.hotkeyName
import xyz.znix.xftl.rendering.DelayedTooltip
import xyz.znix.xftl.replaceArg
import xyz.znix.xftl.systems.*

/**
 * The tooltip for the button representing each system in the player's power bar.
 */
class SystemButtonTooltip(val game: InGameState, val system: AbstractSystem) : DelayedTooltip(game) {
    override fun getText(): String {
        val power = when (system) {
            is MainSystem -> system.powerSupplied
            else -> system.undamagedEnergy
        }

        val levelText: String? = when {
            // While a hacking pulse is running, say what it does
            system.isHackActive -> game.translator["hack_${system.codename}_player"]

            // The level's meaningless for these
            system is Weapons || system is Drones -> null

            // Some systems don't have a text for this
            power <= 0 -> {
                val key = when (system) {
                    is Engines -> "engine_off"
                    is Clonebay -> "clone_off"
                    else -> system.codename + "_off"
                }
                if (key in game.translator.translations) game.translator[key] else null
            }
            else -> {
                val name = system.info.getLevelName(power - 1, game.translator)

                game.translator["level"]
                    .replaceArg(power)
                    .replaceArg(name, 2)
            }
        }

        val lines = ArrayList<String>()
        lines += game.translator["tooltip_" + system.codename]
        if (system is Clonebay && system.undamagedEnergy > 0) {
            val healing = Clonebay.PASSIVE_HEALING[system.undamagedEnergy - 1]
            lines += ""
            lines += game.translator["clonebay_health"].replaceArg(healing) +
                    if (system.damaged) game.translator["clonebay_damaged"] else ""
        }
        if (levelText != null) {
            lines += ""
            lines += levelText
        }

        // TODO make this more modding-friendly
        val skillType: Skill? = when (system) {
            is Piloting -> Skill.PILOTING
            is Engines -> Skill.ENGINES
            is Shields -> Skill.SHIELDS
            is Weapons -> Skill.WEAPONS
            else -> null
        }
        val skillLevel = skillType?.let { system.getSkillLevel(it) }
        if (skillLevel != null && power > 0) {
            val desc = skillType.getDescription(game, skillLevel)
            lines += ""
            lines += game.translator["manning_bonus"].replaceArg(desc)
        }

        if ((system is Doors || system is Sensors) && system.manningCrew != null) {
            lines += ""
            lines += game.translator["manning_bonus"].replaceArg(game.translator["subsystem_manned"])
        }

        lines += ""
        lines += game.translator["status"]
        if (system.scriptedPowerLimit?.let { it < system.energyLevels } == true)
            lines += "-" + game.translator["temp_disabled"]
        val powerStateKey = when (power) {
            system.energyLevels -> if (system is MainSystem) "full_powered" else "full_functional"
            0 -> "unpowered"
            else -> if (system is MainSystem) "partial_powered" else "partial_functional"
        }
        // Subsystems don't have any power to run out of, only damage
        if (power > 0 || system is MainSystem)
            lines += "-" + game.translator[powerStateKey]

        if (power > 0 && system.info.canBeManned && system.manningCrew == null) {
            lines += "-" + game.translator["unmanned"]
        }

        if (system is MainSystem && system.forcedPower > 0) {
            lines += "-" + game.translator[when (system) {
                is Weapons -> "zoltan_rearrange_weapon"
                is Drones -> "zoltan_rearrange_drone"
                else -> "zoltan"
            }]
        }
        if (system.damaged)
            lines += "-" + game.translator[if (system.broken) "destroyed" else "damaged"]
        if (system.isIonised)
            lines += "-" + game.translator["ioned"]

        val room = system.room
        if (room != null && room.fires.any { it != null })
            lines += "-" + game.translator["on_fire"]
        else if (room != null && system.damageProgress != 0f &&
            room.crew.any { it.mode == AbstractCrew.SlotType.INTRUDER }
        )
            lines += "-" + game.translator["sabotaged"]

        if (system.hackedBy?.isPoweredUp == true)
            lines += "-" + game.translator["hacked"]

        if (system is MainSystem) {
            val id = when (system) {
                is Medbay, is Clonebay -> VanillaHotkeys.SYS_POWER_MEDICAL
                else -> "sys_power_" + system.codename
            }
            val add = hotkeyName(game, id)
            val remove = hotkeyName(game, id + "_off")
            if (add != null || remove != null)
                lines += ""
            if (add != null)
                lines += game.translator["add_power"].replaceArg(add)
            if (remove != null)
                lines += game.translator["remove_power"].replaceArg(remove)
            else if (add != null)
                lines += game.translator["remove_power_alt"].replaceArg(add)
        }

        return lines.joinToString("\n")
    }
}
