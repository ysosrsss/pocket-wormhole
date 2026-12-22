package xyz.znix.xftl.game

import xyz.znix.xftl.Constants
import xyz.znix.xftl.Ship
import xyz.znix.xftl.crew.AbstractCrew
import xyz.znix.xftl.crew.LivingCrew
import xyz.znix.xftl.f
import xyz.znix.xftl.rendering.Colour
import xyz.znix.xftl.rendering.Graphics
import xyz.znix.xftl.augments.AugPreigniter
import xyz.znix.xftl.drones.AbstractIndoorsDrone
import xyz.znix.xftl.layout.Room
import xyz.znix.xftl.sector.Beacon
import xyz.znix.xftl.weapons.AbstractWeaponProjectile
import xyz.znix.xftl.weapons.DroneBlueprint
import xyz.znix.xftl.weapons.VengeanceShardProjectile

/**
 * Earning vanilla's achievements during a run, and the ship layouts they
 * unlock: layout B for two of a ship's three achievements, layout C for
 * reaching sector 8 with layout B and Advanced Edition content on.
 *
 * The run's counters are vanilla's own state_vars (fired_shot, used_drone,
 * store_purchase...), kept in [InGameState.vanillaStateVars], so they're
 * saved with the run and carried both ways in vanilla-format saves.
 *
 * Combat ones are tracked per fight (see [Fight]), which starts when a new
 * enemy ship appears.
 */
class AchievementTracker(private val game: InGameState) {
    private val profile: SaveProfile? get() = game.mainGame?.profile

    private val shipFamily: ShipFamily? by lazy { game.content.shipFamilies.byShipId[game.player.name] }

    /** The player's ship family's type A ship, eg PLAYER_SHIP_HARD for any Kestrel. */
    private val familyId: String? get() = shipFamily?.ships?.getOrNull(0)

    private var pollTimer = 0f

    // Not saved: a reload in the middle of these just starts them again.
    private var toughShipAt1Hp = false
    private var countedEnemy: Ship? = null

    private class Popup(val title: String, val name: String, val icon: String?, var time: Float = POPUP_TIME)

    private val popups = ArrayDeque<Popup>()

    fun stat(name: String): Int = game.vanillaStateVars[name] ?: 0

    private fun bump(name: String, by: Int = 1) {
        game.vanillaStateVars[name] = stat(name) + by
    }

    /** The run's sector, counting from 1 like vanilla's achievements. */
    private val sector: Int get() = game.currentBeacon.sector.sectorNumber + 1

    private fun isShip(familyShip: String): Boolean = familyId == familyShip

    // --- Granting ---

    /** Unlock [id] in the profile, with a popup if it's new. */
    fun grant(id: String) {
        // The tutorial earns nothing.
        if (game.tutorial != null) return
        val profile = profile ?: return
        val table = game.content.achievements
        val ach = table.achievements[id] ?: return
        if (profile.getAchievement(ach) != null) {
            // Already earned: only a harder difficulty is worth recording.
            profile.unlockAchievement(ach, game.difficulty)
            return
        }

        // The family's second achievement unlocks its layout B.
        val family = game.content.shipFamilies.families.firstOrNull { id in it.achievements }
        val layoutBBefore = family?.let { profile.isLayoutBUnlocked(it, table) } ?: true

        profile.unlockAchievement(ach, game.difficulty)
        popups += Popup(game.translator["ach_unlocked"], game.translator[ach.name], ach.img)
        game.sounds.getSampleOrWarn("achievement")?.play()

        if (family != null && !layoutBBefore && family.ships.size > 1 && profile.isLayoutBUnlocked(family, table))
            layoutPopup(family.ships[1])
    }

    private fun layoutPopup(shipId: String) {
        val bp = game.blueprintManager.blueprints[shipId] as? ShipBlueprint
        val name = bp?.shipClass?.let { game.translator[it] } ?: shipId
        popups += Popup(game.translator["layout_unlocked"], name, null)
        game.sounds.getSampleOrWarn("unlock")?.play()
    }

    // --- Events from the game ---

    fun onWeaponFired(ship: Ship, weapon: String, missilesUsed: Int) {
        if (ship !== game.player) {
            if (ship === fight.enemy) fight.enemyFired = true
            return
        }
        bump("fired_shot")
        if (missilesUsed > 0) bump("used_missile")
        if (missilesUsed > 0) fight.missileFired = true else fight.otherWeaponUsed = true
        fight.weaponFired = true
        if ("ARTILLERY" in weapon) fight.artilleryFired = true else fight.nonArtilleryFired = true
    }

    fun onBeamKills(ship: Ship, weapon: String, killedThisShot: Int) {
        if (ship === game.player && weapon == "BEAM_BIO" && killedThisShot >= 3 && isShip("PLAYER_SHIP_JELLY"))
            grant("ACH_SLUG_BIO")
    }

    /** A player's beam damaged a room: every room within 5 seconds is ACH_SLICE_DICE. */
    fun onBeamHitRoom(ship: Ship, room: Room) {
        val enemy = fight.enemy ?: return
        if (ship !== game.player || room.ship !== enemy) return
        fight.lastHitByShard = false
        fight.beamHits[room.id] = fight.time
        if (enemy.rooms.all { r -> fight.beamHits[r.id]?.let { fight.time - it < 5f } == true })
            grant("ACH_SLICE_DICE")
    }

    /** A projectile hit [ship]'s hull. */
    fun onHullHit(ship: Ship, projectile: AbstractWeaponProjectile) {
        if (ship === fight.enemy)
            fight.lastHitByShard = projectile is VengeanceShardProjectile
    }

    /** A shot at [ship] hit or missed: dodging, for the player's ship. */
    fun onShotResolved(ship: Ship, missed: Boolean, damage: Int) {
        if (ship !== game.player) return

        if (missed && ship.isCloakActive) {
            fight.cloakAvoided += damage
            if (fight.cloakAvoided >= 9 && isShip("PLAYER_SHIP_STEALTH"))
                grant("ACH_STEALTH_AVOID")
        }

        val engines = ship.engines
        val fullEngines = engines != null && engines.energyLevels >= engines.blueprint.maxPower
                && engines.powerSelected >= engines.energyLevels
        hitStreak = if (missed || !fullEngines) 0 else hitStreak + 1
        if (hitStreak >= 5)
            grant("ACH_BAD_DODGING")
    }

    private var hitStreak = 0

    /** A crewmember killed another in hand-to-hand combat. */
    fun onCrewKilledCrew(killer: AbstractCrew, victim: AbstractCrew) {
        val enemy = game.enemy ?: return
        if (killer.room.ship !== enemy || victim !is LivingCrew || victim.ownerShip !== enemy)
            return

        // A player's boarding drone, aboard the enemy ship.
        if (killer is AbstractIndoorsDrone.Pawn) {
            val kills = (fight.droneKills[killer] ?: 0) + 1
            fight.droneKills[killer] = kills
            if (kills >= 4) grant("ACH_BOARDING_DRONE")
            return
        }

        if (killer !is LivingCrew || killer.ownerShip !== game.player)
            return

        if (isShip("PLAYER_SHIP_ROCK") && victim.room.fires.any { it != null })
            grant("ACH_ROCK_FIRE")

        // The enemy's last crewmember, killed by the player's last one.
        if (isShip("PLAYER_SHIP_MANTIS")) {
            val enemyLeft = enemy.crew.count { it is LivingCrew && it.ownerShip === enemy && it.health > 0f }
            val playerLeft = game.playerCrew.count { it.health > 0f }
            if (enemyLeft == 0 && playerLeft == 1)
                grant("ACH_MANTIS_SURVIVOR")
        }
    }

    /** What happened in the fight with the current enemy ship. */
    private class Fight(val enemy: Ship?, playerHealth: Int) {
        /** Seconds of game time since it started. */
        var time = 0f

        var missileFired = false
        var otherWeaponUsed = false
        var defenseDroneSeen = false
        var fullHealthAtCloak = false

        var weaponFired = false
        var artilleryFired = false
        var nonArtilleryFired = false
        var offensiveDroneUsed = false
        var enemyFired = false

        var lastPlayerHealth = playerHealth
        var hullDamaged = false
        var crewLost = false
        var enemyCrewKilled = 0
        var superShieldDown = false
        var lastHitByShard = false
        var cloakAvoided = 0

        /** When each room (by id) was last hit by a player's beam. */
        val beamHits = HashMap<Int, Float>()

        /** Crew killed by each of the player's boarding drones. */
        val droneKills = HashMap<AbstractCrew, Int>()
    }

    private var fight = Fight(null, 0)
    private var wasCloaked = false

    fun onDroneLaunched(ship: Ship, drone: DroneBlueprint) {
        if (ship !== game.player) return
        bump("used_drone")
        // Offensive: anything that attacks the enemy, for ACH_PACIFIST.
        if (drone.type in OFFENSIVE_DRONES) {
            bump("offensive_drone")
            fight.otherWeaponUsed = true
            fight.offensiveDroneUsed = true
        }
    }

    fun onTeleported(ship: Ship) {
        if (ship === game.player) bump("teleported")
    }

    fun onStoreBought(repair: Boolean) {
        bump(if (repair) "store_repair" else "store_purchase")
    }

    // The levels last seen with the ship window closed: upgrades there can
    // be undone until it closes, so they only count after that.
    private var systemLevels: Map<String, Int>? = null
    private var reactorLevel = 0

    private fun checkUpgrades() {
        if (game.shipUI?.isWindowOpen == true)
            return
        val player = game.player
        val levels = player.systems.associate { it.codename to it.energyLevels }
        val old = systemLevels
        if (old != null) {
            val upgraded = levels.filter { (name, level) -> old[name] != null && level > old[name]!! }.keys
            if (upgraded.isNotEmpty()) bump("system_upgrade")
            if ("weapons" in upgraded) bump("weapon_upgrade")
            if (player.purchasedReactorPower > reactorLevel) bump("reactor_upgrade")
        }
        systemLevels = levels
        reactorLevel = player.purchasedReactorPower
    }

    fun onCrewStartedDying(crew: AbstractCrew) {
        if (crew !is LivingCrew) return
        val enemy = fight.enemy
        if (enemy != null && crew.ownerShip === enemy && game.isEnemyHostile) {
            fight.enemyCrewKilled++
            if (isShip("PLAYER_SHIP_MANTIS") && fight.enemyCrewKilled >= 5 && !fight.hullDamaged && !fight.crewLost)
                grant("ACH_MANTIS_SLAUGHTER")
        }
        if (crew.ownerShip !== game.player) return
        fight.crewLost = true
        // A working clone bay brings them back: they're not lost.
        val clones = game.player.clonebay
        if (clones != null && !clones.broken && clones.powerSelected > 0) return
        bump("lost_crew")
    }

    fun onBlueOption() {
        bump("blue_alien")
        if (isShip("PLAYER_SHIP_FED") && sector <= 5 && stat("blue_alien") >= 4)
            grant("ACH_FED_DIPLOMACY")
    }

    /** A ship's crew was all killed (vanilla's dead_crew). */
    fun onEnemyCrewKilled() {
        checkInvaded()
        bump("dead_crew")
        if (isShip("PLAYER_SHIP_MANTIS") && sector <= 6 && stat("dead_crew") >= 20)
            grant("ACH_MANTIS_CREW_DEAD")
    }

    /** The enemy was defeated with all the player's crew aboard it. */
    private fun checkInvaded() {
        val enemy = game.enemy ?: return
        val crew = game.playerCrew.filter { it.health > 0f }
        if (crew.isNotEmpty() && crew.all { it.room.ship === enemy })
            grant("ACH_INVADE_SHIP")
    }

    private fun onEnemyDestroyed(enemy: Ship) {
        checkInvaded()
        val player = game.player
        if (isShip("PLAYER_SHIP_CIRCLE") && fight.offensiveDroneUsed && !fight.weaponFired)
            grant("ACH_ONLY_DRONES")
        if (isShip("PLAYER_SHIP_FED") && fight.artilleryFired && !fight.nonArtilleryFired && !fight.offensiveDroneUsed
            && !fight.hullDamaged
        )
            grant("ACH_FED_PATIENCE")
        if (isShip("PLAYER_SHIP_ENERGY") && !fight.superShieldDown && player.superShield > 0)
            grant("ACH_ENERGY_SHIELDS")
        if (isShip("PLAYER_SHIP_CRYSTAL") && fight.lastHitByShard)
            grant("ACH_CRYSTAL_SHARD")
        if (player.hasAugment(AugPreigniter.NAME) && fight.weaponFired && !fight.enemyFired)
            grant("ACH_ONE_VOLLEY")

        if (isShip("PLAYER_SHIP_STEALTH") && game.player.cloaking?.active == true && fight.fullHealthAtCloak)
            grant("ACH_STEALTH_DESTROY")
        if (isShip("PLAYER_SHIP_ROCK") && fight.defenseDroneSeen && fight.missileFired && !fight.otherWeaponUsed)
            grant("ACH_ROCK_MISSILES")

        val names = listOfNotNull(enemy.name, enemy.spec?.name)
        if (names.any { "ROCK" in it }) {
            bump("destroyed_rock")
            if (isShip("PLAYER_SHIP_CRYSTAL") && stat("destroyed_rock") >= 10)
                grant("ACH_CRYSTAL_CLASH")
        }
    }

    /** After every jump, at the new beacon. */
    fun onArrived(beacon: Beacon, newSector: Boolean) {
        val env = beacon.environmentType
        if (sector < 8 && (env == Beacon.EnvironmentType.NEBULA || env == Beacon.EnvironmentType.ION_STORM)) {
            bump("nebula")
            if (isShip("PLAYER_SHIP_JELLY") && stat("nebula") >= 30)
                grant("ACH_SLUG_NEBULA")
        }
        if (env.isDangerous || beacon.event.asbTarget != null)
            bump("env_danger")

        if (newSector)
            onSectorReached()
    }

    private fun onSectorReached() {
        if (beaconSectorName() == "CRYSTAL_HOME" && isShip("PLAYER_SHIP_ROCK"))
            grant("ACH_ROCK_CRYSTAL")

        if (sector >= 5) {
            grant("ACH_SECTOR_5")
            if (stat("system_upgrade") == 0 && stat("reactor_upgrade") == 0) grant("ACH_NO_UPGRADES")
            if (stat("fired_shot") == 0 && stat("offensive_drone") == 0 && stat("teleported") == 0) grant("ACH_PACIFIST")
            if (stat("store_repair") == 0) grant("ACH_NO_REPAIR")
            if (isShip("PLAYER_SHIP_ENERGY") && stat("reactor_upgrade") == 0) grant("ACH_ENERGY_MANPOWER")
            if (isShip("PLAYER_SHIP_FED") && stat("weapon_upgrade") == 0) grant("ACH_FED_UPGRADE")
        }

        if (sector >= 8) {
            grant("ACH_SECTOR_8")
            if (stat("used_missile") == 0) grant("ACH_NO_MISSILES")
            if (stat("used_drone") == 0) grant("ACH_NO_DRONES")
            if (stat("store_purchase") == 0) grant("ACH_NO_BUYING")
            if (stat("lost_crew") == 0) grant("ACH_NO_DEATH")
            if (isShip("PLAYER_SHIP_STEALTH") && stat("env_danger") == 0) grant("ACH_STEALTH_TACTICAL")
            if (isShip("PLAYER_SHIP_ANAEROBIC") && stat("higho2") == 0) grant("ACH_LANIUS_OXYGEN")

            // Layout C: reach sector 8 with layout B, AE content on.
            val family = shipFamily
            val profile = profile
            if (family != null && profile != null && game.isAdvancedEdition && family.ships.size > 2
                && family.ships[1] == game.player.name && profile.unlockLayoutC(family)
            ) {
                layoutPopup(family.ships[2])
            }
        }
    }

    private fun beaconSectorName(): String = game.currentBeacon.sector.type.name

    /** A ship was unlocked by its quest: maybe all of them are now. */
    fun onShipUnlocked() {
        val profile = profile ?: return
        if (game.content.shipFamilies.families.all { it.isReallyUnlocked(profile) })
            grant("ACH_UNLOCK_ALL")
    }

    fun onVictory() {
        grant("ACH_WIN_EASY")
        if (game.difficulty != Difficulty.EASY)
            grant("ACH_WIN_NORMAL")
    }

    /** After the run is recorded in the profile: the all-games totals. */
    fun onRunRecorded() {
        val profile = profile ?: return
        if (profile.runs.sumOf { it.scrapCollected } >= 10000) grant("ACH_SCRAP")
        if (profile.runs.sumOf { it.shipsDefeated } >= 1000) grant("ACH_SHIPS")
    }

    // --- Polled each half second of game time ---

    fun update(dt: Float) {
        // Every frame: the fight's state, which changes quickly.
        val enemy = game.enemy
        val player = game.player
        if (fight.enemy !== enemy)
            fight = Fight(enemy, player.health)
        if (enemy != null) {
            fight.time += dt
            if (player.health < fight.lastPlayerHealth) fight.hullDamaged = true
            fight.lastPlayerHealth = player.health
            if (player.superShield == 0) fight.superShieldDown = true
            if (player.drones?.drones?.any { it?.instance != null && it.type.type in OFFENSIVE_DRONES } == true)
                fight.offensiveDroneUsed = true

            if (enemy.drones?.drones?.any { it?.instance != null && it.type.type == DroneBlueprint.DroneType.DEFENSE } == true)
                fight.defenseDroneSeen = true

            val cloaked = game.player.cloaking?.active == true
            if (cloaked && !wasCloaked) {
                fight.fullHealthAtCloak = enemy.health >= enemy.maxHealth
                fight.cloakAvoided = 0
            }
            if (!cloaked)
                fight.fullHealthAtCloak = false
            wasCloaked = cloaked

            if (enemy.isDead && countedEnemy !== enemy && game.isEnemyHostile && enemy.boss == null) {
                countedEnemy = enemy
                onEnemyDestroyed(enemy)
            }
        }

        pollTimer += dt
        if (pollTimer < POLL_INTERVAL) return
        pollTimer = 0f

        checkUpgrades()

        // Lanius: oxygen above 20%, from the first jump on.
        if (game.scoreBeaconsVisited > 0 && player.averageOxygen > 0.2f)
            game.vanillaStateVars["higho2"] = 1

        when (familyId) {
            "PLAYER_SHIP_HARD" -> {
                val races = game.playerCrew.map { it.blueprint.name }.toSet()
                if (races.size >= 6) grant("ACH_UNITED_FEDERATION")
                if (player.systems.size >= 11) grant("ACH_FULL_ARSENAL")
                if (player.health == 1) toughShipAt1Hp = true
                if (toughShipAt1Hp && player.health >= player.maxHealth) grant("ACH_TOUGH_SHIP")
            }

            "PLAYER_SHIP_ENERGY" -> {
                if (player.mainSystems.sumOf { it.powerSelected } >= 29) grant("ACH_ENERGY_POWER")
            }

            "PLAYER_SHIP_CIRCLE" -> {
                if ((player.drones?.drones?.count { it?.instance != null } ?: 0) >= 3) grant("ACH_ROBOTIC")
                if (enemy != null && game.isEnemyHostile && enemy.systems.count { it.isIonised } >= 4)
                    grant("ACH_IONED")
            }

            "PLAYER_SHIP_CRYSTAL" -> {
                if (enemy != null && game.isEnemyHostile && enemy.rooms.any { room ->
                        room.lockdownTimer > 0f && room.crew.count { it is LivingCrew && it.ownerShip === enemy } >= 4
                    })
                    grant("ACH_CRYSTAL_LOCKDOWN")
            }

            "PLAYER_SHIP_ANAEROBIC" -> {
                if (player.scrap >= 600) grant("ACH_LANIUS_SCRAP")
                if (player.hacking?.active == true && player.mindControl?.active == true
                    && player.backupBattery?.timeRemaining != null
                )
                    grant("ACH_LANIUS_ADVANCED")
            }
        }

        if (enemy != null && game.isEnemyHostile) {
            // Every square of the enemy ship on fire.
            if (enemy.rooms.all { room -> room.fires.all { it != null } })
                grant("ACH_BURNING")

            // Slug: every enemy room seen without working sensors.
            if (familyId == "PLAYER_SHIP_JELLY" && player.sensors?.providesEnemyVision != true
                && enemy.rooms.all { it.playerHasVision }
            )
                grant("ACH_SLUG_VISION")
        }

        // Any ship: suffocate a crewed, hostile enemy.
        if (enemy != null && game.isEnemyHostile && !enemy.isAutomated && !enemy.isAutoScout
            && enemy.oxygen != null && enemy.averageOxygen < 0.05f
        )
            grant("ACH_SUFFOCATE")
    }

    // --- The popups, top-centre like vanilla's ---

    private var lastRender = 0L

    /** Drawn over the game; the popups count down in real time. */
    fun render(g: Graphics) {
        val now = System.nanoTime()
        val dt = if (lastRender == 0L) 0f else ((now - lastRender) / 1e9f).coerceAtMost(0.1f)
        lastRender = now

        val popup = popups.firstOrNull() ?: return
        popup.time -= dt
        if (popup.time <= 0f) {
            popups.removeFirst()
            return
        }

        val w = 360
        val h = 84
        val x = 640 - w / 2
        val y = 86
        g.colour = Constants.SECTOR_CUTOUT_TEXT
        Buttons.drawRounded(g, x - 2, y - 2, w + 4, h + 4, 6)
        g.colour = POPUP_BACKGROUND
        Buttons.drawRounded(g, x, y, w, h, 5)

        var textX = x + 14
        popup.icon?.let {
            game.getImg(it).draw(x + 10, y + 10)
            textX = x + 10 + 64 + 12
        }
        titleFont.drawString(textX.f, y + 34f, popup.title, Constants.UI_BUTTON_HOVER)
        nameFont.drawString(textX.f, y + 60f, popup.name, Constants.SECTOR_CUTOUT_TEXT)
    }

    private val titleFont by lazy { game.getFont("JustinFont12Bold") }
    private val nameFont by lazy { game.getFont("JustinFont10") }

    companion object {
        private const val POLL_INTERVAL = 0.5f
        private const val POPUP_TIME = 4f

        private val OFFENSIVE_DRONES = setOf(
            DroneBlueprint.DroneType.COMBAT, DroneBlueprint.DroneType.BOARDER,
            DroneBlueprint.DroneType.HACKING
        )

        private val POPUP_BACKGROUND = Colour(30, 32, 34, 235)
    }
}
