package xyz.znix.xftl.drones

import org.jdom2.Element
import xyz.znix.xftl.Ship
import xyz.znix.xftl.crew.AbstractCrew
import xyz.znix.xftl.crew.LivingCrew
import xyz.znix.xftl.f
import xyz.znix.xftl.layout.Room
import xyz.znix.xftl.math.ConstPoint
import xyz.znix.xftl.math.IPoint
import xyz.znix.xftl.rendering.Graphics
import xyz.znix.xftl.savegame.ObjectRefs
import xyz.znix.xftl.savegame.RefLoader
import xyz.znix.xftl.savegame.SaveUtil
import xyz.znix.xftl.weapons.AbstractWeaponBlueprint
import xyz.znix.xftl.weapons.Damage
import xyz.znix.xftl.weapons.DroneBlueprint
import xyz.znix.xftl.weapons.FlyingDroneProjectile

class BoardingDrone(type: DroneBlueprint) : AbstractIndoorsDrone(type) {
    /**
     * The Ion Intruder doesn't fight or sabotage systems. Instead, it regularly
     * ionises the system in its room and stuns the crew there, then moves on.
     *
     * Nothing but the name tells it apart in the blueprint.
     */
    private val isIonIntruder: Boolean = type.name == "BOARDER_ION"

    /** The room an Ion Intruder last let off a pulse in, which it avoids. */
    var lastIonisedRoom: Room? = null
        private set

    /** The time since the last pulse, or since the last time it had to be called off. */
    private var pulseTimer = 0f

    /** How long the Ion Intruder has been charging a pulse for, or null if it isn't. */
    private var pulseCharge: Float? = null

    override val occupancySlotType get() = AbstractCrew.SlotType.INTRUDER

    // It looks like anti-personnel and boarding drones use the same images?
    override val pawnCodename: String get() = "battle"

    // The Ion Intruder has its own animations, but there's no race for it.
    override val pawnSpriteName: String get() = if (isIonIntruder) "boarder_ion" else pawnCodename

    private var projectile: FlyingDrone? = null

    override fun init(ownerShip: Ship) {
        super.init(ownerShip)

        // If we're being deserialised, don't launch another drone.
        if (projectile == null && pawn == null) {
            launchDroneProjectile()
        }
    }

    private fun launchDroneProjectile() {
        val enemyShip = ownerShip.sys.getEnemyOf(ownerShip)!!
        val target = enemyShip.rooms.random()
        projectile = FlyingDrone(target)

        // Start in the centre of the drones room, per vanilla
        val startingPoint = ownerShip.drones!!.room!!.pixelCentre

        // The direction the drone flies in depends on whether this is
        // a player ship or an enemy ship, as it's supposed to go
        // forwards out of both of them.
        val endPoint = startingPoint + ownerShip.weaponFireDirection * 5000

        projectile!!.setInitialPath(startingPoint, endPoint)

        ownerShip.projectiles += projectile!!
    }

    // Which room the drone goes to is up to IntruderCrewAI.
    override fun updatePawn(dt: Float) {
        if (isIonIntruder)
            updatePulse(dt)
    }

    private fun updatePulse(dt: Float) {
        val pawn = pawn as? BoardingPawn ?: return
        if (pawn.isStunned || pawn.currentAction == AbstractCrew.Action.DYING)
            return

        val charge = pulseCharge
        if (charge == null) {
            // This keeps counting while walking, but the charge is then lost.
            pulseTimer += dt
            if (pulseTimer > PULSE_INTERVAL) {
                pulseTimer = 0f
                pulseCharge = 0f
                ownerShip.sys.sounds.getSampleOrWarn("ionBoarderCharge")?.play()
            }
        } else if (pawn.pathingTarget != null || !pawn.standingShipHostile || !roomHasWorkingSystem(pawn.room)) {
            pulseCharge = null
        } else if (charge + dt < PULSE_CHARGE_TIME) {
            pulseCharge = charge + dt
        } else {
            pulseCharge = null
            pulseTimer = 0f
            firePulse(pawn)
        }

        pawn.updateChargeAnimation()
    }

    override fun onPowerChanged() {
        super.onPowerChanged()

        // Start over when switched off
        pulseTimer = 0f
        pulseCharge = null
    }

    private fun firePulse(pawn: Pawn) {
        val room = pawn.room
        lastIonisedRoom = room
        ownerShip.sys.sounds.getSampleOrWarn("ionHit1")?.play()

        room.ship.damage(room, Damage().apply { ionDamage = PULSE_ION_DAMAGE })

        // Only the enemies of the ship that sent the drone are stunned.
        for (crew in room.crew) {
            val crewOwner = when (crew) {
                is LivingCrew -> crew.ownerShip
                is Pawn -> crew.drone.ownerShip
                else -> null
            }
            if (crewOwner != ownerShip)
                crew.stun(PULSE_STUN_TIME)
        }
    }

    override fun update(dt: Float) {
        super.update(dt)

        // Check if the player ship jumped away or shot down the projectile
        if (pawn != null)
            return

        val projectile = this.projectile
        if (projectile == null) {
            // No projectile and no pawn? This probably shouldn't happen.
            destroy()
            return
        }

        // Check if the enemy ship changed, for example if it was killed.
        val enemyShip = ownerShip.sys.getEnemyOf(ownerShip)
        if (enemyShip == null || enemyShip != projectile.targetShip) {
            destroy()
            return
        }

        if (!ownerShip.projectiles.contains(projectile) && !enemyShip.projectiles.contains(projectile)) {
            // The projectile has vanished, for example if it was
            // greeted by a defence drone.
            destroy()
        }
    }

    private fun roomHasWorkingSystem(room: Room): Boolean {
        val system = room.system ?: return false

        // Can we damage it further?
        return system.damagedEnergyLevels != system.energyLevels
    }

    override fun removeInstance() {
        super.removeInstance()

        // If a flying drone was sent out, get rid of it.
        projectile?.destroyFlying()
    }

    override fun drawPawn() {
        // TODO draw the green glow when turned on
    }

    override fun makePawn(room: Room): Pawn = BoardingPawn(room)

    // A drone still flying when the ship it was sent at leaves (destroyed,
    // or it jumped away) is destroyed on its next update - but a save made
    // before that (eg when the dialogue about the fight's end closes) would
    // reference its target room on a ship that isn't in the save. That
    // aborted the whole save, and the next load crashed.
    override fun isSaveable(refs: ObjectRefs): Boolean {
        val flying = projectile
        return super.isSaveable(refs) && (flying == null || refs.contains(flying.target.ship))
    }

    override fun saveToXML(elem: Element, refs: ObjectRefs) {
        super.saveToXML(elem, refs)

        if (isIonIntruder) {
            SaveUtil.addAttrFloat(elem, "pulseTimer", pulseTimer)
            pulseCharge?.let { SaveUtil.addAttrFloat(elem, "pulseCharge", it) }
            lastIonisedRoom?.let { SaveUtil.addRoomRef(elem, "lastIonisedRoom", refs, it) }
        }

        if (projectile != null) {
            val projectileElem = Element("projectile")
            SaveUtil.addRoomRef(elem, "targetRoom", refs, projectile!!.target)
            projectile!!.saveToXML(projectileElem, refs)
            elem.addContent(projectileElem)
        }
    }

    override fun loadFromXML(elem: Element, refs: RefLoader, containingShip: Ship) {
        // Load the flying projectile first, before onInit is called.
        val projectileElem = elem.getChild("projectile")
        if (projectileElem != null) {
            SaveUtil.getRoomRef(elem, "targetRoom", refs) { target ->
                projectile = FlyingDrone(target)
                projectile!!.loadPropertiesFromXML(projectileElem, refs)
                containingShip.projectiles.add(projectile!!)
            }
        }

        super.loadFromXML(elem, refs, containingShip)

        // Only do this now, as setting up the pawn can't use the charging animation.
        // These are missing in saves from before the Ion Intruder did anything.
        pulseTimer = elem.getAttributeValue("pulseTimer")?.toFloat() ?: 0f
        pulseCharge = elem.getAttributeValue("pulseCharge")?.toFloat()
        if (elem.getChild("lastIonisedRoom") != null) {
            SaveUtil.getRoomRef(elem, "lastIonisedRoom", refs) { lastIonisedRoom = it }
        }
    }

    /**
     * The projectile that represents the drone flying through space towards
     * the target ship.
     */
    inner class FlyingDrone(val target: Room) : FlyingDroneProjectile(target.ship) {
        // We have to use our target ship for initialisation, as we're deserialised
        // before ownerShip is set.
        private val game = target.ship.sys

        // The portrait frame of the robot, which is shown on top
        // of the thruster sprite
        val portrait = game.animations["${pawnSpriteName}_portrait"].spriteAt(game, 0)

        val thruster = game.getImg("img/ship/drones/boarder_engine.png")

        // Fished out with x32dbg as I couldn't be bothered to find
        // it via static analysis, and it's not guaranteed to be correct
        // if I got some addresses swapped.
        // Note it has a 16x multiplier, to convert it from pixels per
        // SpeedFactor to pixels per second. See doc/reveng-general.md.
        override val speed: Int
            get() = when {
                // Pause when the drone is powered off
                !isPowered -> 0

                // Pause when the target is cloaked
                target.ship.isCloakActive -> 0

                // Regular speed
                else -> 18 * 16
            }

        override var drawUnderShip: Boolean = true

        override val isMissileForDD: Boolean get() = true

        // Can't collide with drones
        override val antiDroneBP: AbstractWeaponBlueprint? get() = null
        override val antiDroneExemption: Ship? get() = null

        override val drone: AbstractDrone get() = this@BoardingDrone

        override fun reachedTarget() {
            // We've hit our target room.

            destroyFlying()

            // Spawn the drone pawn in the target room
            spawn(target)

            // Breaking through the hull always leaves a breach.
            target.ship.damage(target, Damage().apply { breachChance = 100 })

            // If the drone ended up in a different room due to
            // the target being full, move it back but leave it
            // pathing to somewhere else.
            if (pawn!!.room != target) {
                pawn!!.jumpTo(target, ConstPoint.ZERO)
            }
        }

        fun destroyFlying() {
            dead = true
            projectile = null

            // If there's even a single update where both the drone and projectile
            // are alive, this will cause a great deal of trouble since the drone
            // will be serialised twice - once due to being in the projectiles list,
            // and once from being in the crew list.
            // Thus we have to remove ourselves immediately.
            target.ship.projectiles.remove(this)
        }

        override fun renderPreTranslated(g: Graphics) {
            // Centre the drone on the supplied x,y coordinates.
            val size = portrait.imageSize
            val offset = ConstPoint(-size.x / 2, -size.y / 2)

            // 'up' in the sprite is forwards, rotate it so that is the case.
            val angleOffset = 90 // In degrees because that's what Slick uses.

            g.rotate(0f, 0f, angleOffset.f)

            portrait.draw(offset)
            thruster.draw(offset)
        }

        override fun onSwitchedToTarget() {
            super.onSwitchedToTarget()

            drawUnderShip = false
        }

        override fun calculateTargetPosition(): IPoint {
            // Copied from AbstractWeaponProjectile.

            // Aim for the centre of the target room.
            return target.pixelCentre
        }

        override fun hitOtherProjectile(currentSpace: Ship) {
            currentSpace.playCentredAnimation(explodeAnimation, position)
        }

        override fun crossedShieldLine() {
            super.crossedShieldLine()

            // Hitting a super shield doesn't damage it, but does destroy the drone.
            if (target.ship.superShield > 0) {
                destroy()
                target.ship.playCentredAnimation(explodeAnimation, position)
            }
        }

        override fun saveToXML(elem: Element, refs: ObjectRefs) {
            super.saveToXML(elem, refs)

            SaveUtil.addAttrBool(elem, "drawUnderShip", drawUnderShip)
        }

        override fun loadPropertiesFromXML(elem: Element, refs: RefLoader) {
            super.loadPropertiesFromXML(elem, refs)

            drawUnderShip = SaveUtil.getAttrBool(elem, "drawUnderShip")
        }
    }

    private inner class BoardingPawn(room: Room) : AbstractIndoorsDrone.Pawn(room) {
        // Always fight by shooting a laser
        override val canPunch: Boolean get() = false
        override val canFight: Boolean get() = !isIonIntruder
        override val canSabotage: Boolean get() = !isIonIntruder
        override val attackDamageMult: Float get() = 1.2f

        override val maxHealth: Float get() = if (isIonIntruder) 125f else 150f

        private var showingCharge = false

        override fun updateAnimation() {
            if (pulseCharge != null && isActive) {
                showingCharge = true
                icon = game.animations["${codename}_ion"].startSingle(game)
                return
            }
            showingCharge = false
            super.updateAnimation()
        }

        /** Switch to or from the charging animation, if required. */
        fun updateChargeAnimation() {
            if (showingCharge != (pulseCharge != null))
                updateAnimation()
        }
    }

    companion object {
        // How long the Ion Intruder waits between pulses, and how long it then
        // charges for: the one-second animation, then a short pause.
        private const val PULSE_INTERVAL = 6f
        private const val PULSE_CHARGE_TIME = 1f + 1.25f

        private const val PULSE_ION_DAMAGE = 3
        private const val PULSE_STUN_TIME = 6f
    }
}
