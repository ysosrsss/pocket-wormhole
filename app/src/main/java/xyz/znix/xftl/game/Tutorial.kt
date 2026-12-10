package xyz.znix.xftl.game

import xyz.znix.xftl.Constants
import xyz.znix.xftl.crew.AbstractCrew
import xyz.znix.xftl.f
import xyz.znix.xftl.layout.Room
import xyz.znix.xftl.rendering.Colour
import xyz.znix.xftl.rendering.Graphics
import xyz.znix.xftl.sector.Beacon
import xyz.znix.xftl.sys.PlatformSpecific
import xyz.znix.xftl.weapons.Damage

/**
 * Vanilla's tutorial, from the main menu's TUTORIAL: the tutorial Kestrel
 * (PLAYER_SHIP_EASY) and vanilla's own steps and texts (text_tutorial.xml,
 * the _PC or _IPAD version for the platform), with its events
 * (TUTORIAL_START, TUTORIAL_ENEMY and its pirate, TUTORIAL_MISSILE).
 *
 * Each step shows its text in a box; it ends with CONTINUE, or by doing
 * what it asks (power the engines, repair them, put out the fire, jump,
 * fight...). The run isn't saved, earns nothing and isn't recorded; the
 * last step goes back to the main menu.
 *
 * Simplified from vanilla: no arrows pointing at the interface yet.
 */
class Tutorial(private val game: InGameState) {
    private val touch = PlatformSpecific.INSTANCE.isTouchUi

    private inner class Step(
        val key: String?,
        val onStart: () -> Unit = {},
        /** Null: the step ends with CONTINUE. */
        val done: (() -> Boolean)? = null,
    )

    private val player get() = game.player
    private val engineRoom: Room? get() = player.engines?.room

    private var weaponFired = false
    private var arrived = false

    init {
        // As the tutorial's texts describe: only the two-shot laser to start
        // with (the Artemis comes from TUTORIAL_MISSILE), and a weapon system
        // of 2 bars, to upgrade for the pirate's beam.
        for (hp in player.hardpoints) {
            if (hp.weapon?.type?.name == "MISSILES_2_PLAYER")
                hp.weapon = null
        }
        player.weapons?.let { it.energyLevels = minOf(it.energyLevels, 2) }
    }

    private val steps: List<Step> = listOfNotNull(
        Step("SHIP_INTRO_1"),
        Step("SHIP_INTRO_2"),
        Step("SHIP_INTRO_3"),
        if (touch) Step("IPAD_TOOLTIPS") else Step("SHIP_INTRO_4"),
        Step("SHIP_INTRO_5"),

        Step("POWER_SYSTEM_1", onStart = {
            // Vanilla starts the tutorial with the engines off.
            val engines = player.engines
            while (engines != null && engines.powerSelected > 0) engines.decreasePower()
        }),
        Step("POWER_SYSTEM_2", done = { (player.engines?.powerSelected ?: 1) > 0 }),

        Step("DAMAGE_SYSTEM_1", onStart = {
            engineRoom?.let { room ->
                // Nobody in the engine room yet: sending crew there is the next step.
                val away = player.medbay?.room ?: player.rooms.first { it !== room }
                for (crew in player.crew.filter { it.room === room })
                    crew.jumpTo(player.findSpaceForCrew(away, AbstractCrew.SlotType.CREW))
                player.damage(room, Damage().apply { hullDamage = 2 })
            }
        }),
        Step("DAMAGE_SYSTEM_2"),
        Step("DAMAGE_SYSTEM_3", done = { player.crew.any { it.room === engineRoom } }),
        Step("DAMAGE_SYSTEM_4", done = { (player.engines?.damagedEnergyLevels ?: 0) == 0 }),
        Step("DAMAGE_SYSTEM_5"),
        Step("DAMAGE_SYSTEM_5_5"),

        if (touch) Step("FIRE_IPAD_1", onStart = { startFire() }) else null,
        if (touch) Step("FIRE_IPAD_2", done = { noFires() })
        else Step("FIRE_PC_1", onStart = { startFire() }, done = { noFires() }),
        Step("FIRE_END"),

        Step("DAMAGE_SYSTEM_6"),
        Step("DAMAGE_SYSTEM_7", onStart = { setUpEnemyBeacons() }),
        Step("STAR_MAP_1", done = { arrived }),

        // The TUTORIAL_ENEMY dialogue comes first, with the pirate.
        Step("COMBAT_0", done = { game.isPaused }),
        if (touch) Step("COMBAT_IPAD_0") else null,
        Step("COMBAT_1", done = { player.hardpoints.any { it.weapon?.isPowered == true } }),
        Step("COMBAT_2", done = { weaponFired }),
        Step("COMBAT_3"),
        // Vanilla gives the Artemis here, with its own dialogue.
        Step("COMBAT_4", onStart = { showEvent("TUTORIAL_MISSILE") }),
        Step("COMBAT_4_5"),
        Step("COMBAT_4_6"),
        // Fight on: the pirate's reward dialogue follows.
        Step(null, done = { game.enemy == null || game.enemy!!.isDead || !game.isEnemyHostile }),

        Step("INVENTORY_1", done = { game.shipUI.openWindow is ShipWindow }),
        Step("INVENTORY_2"),
        Step("COMBAT_5"),
        Step("UPGRADES_1"),
        Step("UPGRADES_1_2", done = {
            (player.weapons?.energyLevels ?: 0) >= 3 && game.shipUI.openWindow !is ShipWindow
        }),
        Step("UPGRADES_2", done = {
            player.hardpoints.any { it.weapon?.isPowered == true && it.weapon!!.type.power >= 3 }
        }),
        Step("UPGRADES_3"),
        Step("DONE_1"),
    )

    private var index = -1
    private var started = false

    private val textFont by lazy { game.getFont("JustinFont10") }
    private val buttonFont by lazy { game.getFont("JustinFont12Bold") }

    private val current: Step? get() = steps.getOrNull(index)

    fun onWeaponFired() {
        weaponFired = true
    }

    fun onArrived() {
        arrived = true
    }

    private fun next() {
        index++
        val step = current
        if (step == null) {
            game.mainGame?.switchToMainMenu()
            return
        }
        step.onStart()
    }

    /** No box while an event's dialogue is up: it waits. */
    private val hidden: Boolean get() = game.shipUI.openWindow is DialogueWindow

    private var mouseX = 0
    private var mouseY = 0

    fun update(mouseX: Int, mouseY: Int) {
        this.mouseX = mouseX
        this.mouseY = mouseY
        if (!started) {
            // After the TUTORIAL_START dialogue.
            if (hidden) return
            started = true
            next()
        }
        if (hidden) return
        val done = current?.done ?: return
        if (done()) next()
    }

    private fun text(key: String): String {
        val t = game.translator.translations
        val name = "tutorial_$key"
        val raw = (if (touch) t["${name}_IPAD"] else t["${name}_PC"]) ?: t[name] ?: key
        return raw.replace("\\n", "\n")
    }

    // The box: top-centre, over the ship and its windows.
    private var buttonArea: IntArray? = null

    fun render(g: Graphics) {
        buttonArea = null
        val step = current ?: return
        val key = step.key ?: return
        if (!started || hidden) return

        val arrow = arrowTarget(key)
        arrow?.let { (point, down) -> drawArrow(g, point.first, point.second, down) }

        val lines = text(key).split("\n").flatMap { if (it.isEmpty()) listOf("") else textFont.wrapString(it, BOX_W - 28) }
        val hasButton = step.done == null
        val h = 18 + lines.size * LINE_H + (if (hasButton) 40 else 8)

        // Out of the way of the ship screen (right of it) and the map (below it).
        val window = game.shipUI.openWindow
        // An arrow up at the top bar would run under the box: move it aside.
        val boxX = if (window is ShipWindow) 810 else if (arrow?.second == false) 830 else BOX_X
        val boxY = if (window != null && window !is ShipWindow) 720 - h - 8 else BOX_Y

        g.colour = Constants.SECTOR_CUTOUT_TEXT
        Buttons.drawRounded(g, boxX - 2, boxY - 2, BOX_W + 4, h + 4, 6)
        g.colour = BOX_BACKGROUND
        Buttons.drawRounded(g, boxX, boxY, BOX_W, h, 5)

        var y = boxY + 18f
        for (line in lines) {
            textFont.drawString(boxX + 14f, y, line, Constants.SECTOR_CUTOUT_TEXT)
            y += LINE_H
        }

        if (hasButton) {
            val bw = 150
            val bh = 28
            val bx = boxX + BOX_W - bw - 12
            val by = boxY + h - bh - 8
            val hover = mouseX in bx until bx + bw && mouseY in by until by + bh
            g.colour = if (hover) Constants.UI_BUTTON_HOVER else Constants.SECTOR_CUTOUT_TEXT
            Buttons.drawRounded(g, bx, by, bw, bh, 3)
            buttonFont.drawStringCentred(bx.f, by + 19f, bw.f, game.translator["continue"].uppercase(), BUTTON_TEXT)
            buttonArea = intArrayOf(bx, by, bw, bh)
        }
    }

    /**
     * What the step's arrow points at, in screen space, and whether it
     * points down (at the bottom of the screen) or up (at the top bar).
     * The tutorial ship is always the same, so the bottom bar is too.
     */
    private fun arrowTarget(key: String): Pair<Pair<Int, Int>, Boolean>? {
        val window = game.shipUI.openWindow
        return when (key) {
            "POWER_SYSTEM_2" -> (189 to 640) to true
            "DAMAGE_SYSTEM_3" -> engineRoom?.let { room ->
                val offset = game.playerShipOffset
                (offset.x + room.pixelCentre.x to offset.y + room.offsetY) to true
            }
            "STAR_MAP_1" -> if (window == null) (625 to 82) to false else null
            "COMBAT_1", "COMBAT_2" -> (595 to 578) to true
            "INVENTORY_1", "UPGRADES_1_2" -> if (window == null) (729 to 82) to false else null
            else -> null
        }
    }

    /** Vanilla's tutorial arrow, flashing red and white and bobbing towards [x],[y]. */
    private fun drawArrow(g: Graphics, x: Int, y: Int, down: Boolean) {
        val time = System.currentTimeMillis()
        val img = game.getImg(if ((time / 400) % 2 == 0L) "img/tutorial/arrow.png" else "img/tutorial/arrow2.png")
        val bob = (Math.sin(time / 150.0) * 4).toFloat()
        g.pushTransform()
        g.translate(x.f, y.f)
        g.rotate(0f, 0f, if (down) 90f else -90f)
        img.draw(-img.width - 6 + bob, -img.height / 2f)
        g.popTransform()
    }

    /** A left click: true if it pressed CONTINUE. */
    fun mouseClick(x: Int, y: Int): Boolean {
        val (bx, by, bw, bh) = buttonArea ?: return false
        if (x !in bx until bx + bw || y !in by until by + bh) return false
        next()
        return true
    }

    private fun noFires(): Boolean = player.rooms.all { room -> room.fires.all { it == null } }

    /** Vanilla's fire in an airlock room, to put out by opening its doors. */
    private fun startFire() {
        val airlockRooms = player.rooms.filter { room -> room.doors.any { it.isAirlock } }
        val room = airlockRooms.firstOrNull { it.system == null } ?: airlockRooms.firstOrNull() ?: return
        room.spawnFireAt(0)
    }

    /** Every other beacon of the sector holds the tutorial's pirate. */
    private fun setUpEnemyBeacons() {
        val here = game.currentBeacon
        for (beacon: Beacon in here.sector.beacons) {
            if (beacon !== here)
                beacon.event = game.eventManager["TUTORIAL_ENEMY"].resolve()
        }
    }

    private fun showEvent(name: String) {
        game.showEventDialogue(game.eventManager[name].resolve(), 0)
    }

    companion object {
        private const val BOX_X = 420
        private const val BOX_Y = 78
        private const val BOX_W = 440
        private const val LINE_H = 17

        private val BOX_BACKGROUND = Colour(30, 32, 34, 235)
        private val BUTTON_TEXT = Colour(30, 32, 34)
    }
}
