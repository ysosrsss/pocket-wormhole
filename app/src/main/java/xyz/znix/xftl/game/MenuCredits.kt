package xyz.znix.xftl.game

import xyz.znix.xftl.Datafile
import xyz.znix.xftl.FTLFile
import xyz.znix.xftl.SILFontLoader
import xyz.znix.xftl.rendering.Colour
import xyz.znix.xftl.rendering.Graphics
import xyz.znix.xftl.rendering.Image

/** One line of a credits roll, and the space it takes. */
class RollLine(val text: String, val font: SILFontLoader, val height: Float)

/**
 * Vanilla's credits roll: the studio and staff, the translators, the
 * Kickstarter thank-you with the backers from data/credits.txt, then the
 * third-party libraries. The texts are vanilla's own (text_misc.xml), so
 * they follow the game's language; missing ones are skipped.
 */
fun buildCreditsRoll(
    lookup: (String) -> String?,
    df: Datafile,
    headingFont: SILFontLoader,
    nameFont: SILFontLoader,
    backerFont: SILFontLoader,
): List<RollLine> {
    val lines = ArrayList<RollLine>()

    fun add(key: String, font: SILFontLoader, height: Float) {
        val text = lookup(key) ?: return
        for (line in font.wrapString(text, WRAP_WIDTH))
            lines += RollLine(line, font, height)
    }

    fun heading(key: String) = add(key, headingFont, 34f)
    fun name(key: String) = add(key, nameFont, 30f)
    fun gap(height: Float = 40f) {
        lines += RollLine("", nameFont, height)
    }

    heading("game_from"); name("subset_games"); gap()
    heading("created_by"); name("matthew_justin"); gap()
    heading("addition_code"); name("andrew_church"); gap()
    heading("music_by"); name("ben_prunty"); gap()
    heading("writing_by"); name("tom_jubert"); gap()
    heading("guest_writer"); name("chris_a"); gap()
    heading("additional_art"); name("bryan_ma"); gap()
    heading("editing"); name("alison_w"); gap()
    heading("additional_testing"); name("family_friends"); gap(80f)

    heading("credits_loc_riotloc"); gap(20f)
    for (lang in listOf("project", "fr", "it", "de", "es", "pl", "pt_BR", "ru")) {
        heading("credits_loc_$lang"); name("credits_loc_${lang}_names"); gap(20f)
    }
    heading("credits_loc_ja"); name("credits_loc_ja_84"); name("credits_loc_ja_names"); gap(80f)

    heading("kickstarter"); gap()
    for (backer in backerNames(df))
        lines += RollLine(backer, backerFont, 20f)
    gap(80f)

    heading("third_party"); name("folder"); gap(20f)
    for (key in listOf("freetype", "bass", "rapidxml", "font_halflife", "font_dotgothic"))
        name(key)

    return lines
}

/** The backers, from data/credits.txt. */
fun backerNames(df: Datafile): List<String> {
    val text = df.readString(FTLFile("data/credits.txt"))
    return text.split('\n')
        .map { it.trimEnd('\r').trim() }
        .filter { it.isNotEmpty() }
}

private const val WRAP_WIDTH = 1100

/**
 * The main menu's CREDITS: like vanilla, the credits roll scrolling up over
 * the stars - the same roll as after a victory, without the thank-you
 * blurb. A click or Escape (Back on Android) returns to the menu, as does
 * the end of the roll.
 */
class MenuCredits(
    private val background: Image,
    private val lines: List<RollLine>,
    private val onClose: () -> Unit,
) {
    private var elapsed = 0f

    private val totalHeight = lines.sumOf { it.height.toDouble() }.toFloat()

    fun update(dt: Float) {
        elapsed += dt
        if (offset > SCREEN_H + totalHeight)
            onClose()
    }

    private val offset: Float get() = (elapsed - START_DELAY).coerceAtLeast(0f) * SCROLL_SPEED

    fun draw(g: Graphics) {
        background.draw(0f, 0f)

        // The roll starts just below the screen; only what's on screen is drawn.
        var y = SCREEN_H + TOP_GAP - offset
        for (line in lines) {
            if (y > -line.height && y < SCREEN_H + line.height && line.text.isNotEmpty())
                line.font.drawStringCentred(SCREEN_W / 2f, y, 0f, line.text, Colour.white)
            y += line.height
        }
    }

    fun mouseClicked() = onClose()
    fun escapePressed() = onClose()

    companion object {
        private const val SCREEN_W = 1280f
        private const val SCREEN_H = 720f
        private const val TOP_GAP = 30f
        private const val START_DELAY = 0.5f

        // As fast as the victory credits.
        private const val SCROLL_SPEED = 120f
    }
}
