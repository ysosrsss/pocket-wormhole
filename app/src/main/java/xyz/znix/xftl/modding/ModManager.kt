package xyz.znix.xftl.modding

import com.pocketwormhole.android.SafeXML
import xyz.znix.xftl.sys.PlatformSpecific
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/**
 * Installs, enables and removes the Slipstream mods in the mods folder.
 *
 * Datafile.loadWithMods only reads `order.txt`, loading each line as a mod
 * and skipping lines starting with `//`. A disabled mod is kept in that file
 * as `//name`, so it stays in its place in the load order when re-enabled.
 * Mods are applied when the datafile loads, so changes need a restart.
 */
object ModManager {
    class Entry(val name: String, val enabled: Boolean)

    /** What a mod says about itself, in its mod-appendix/metadata.xml. */
    class Info(val title: String?, val author: String?, val version: String?, val description: String?)

    class InvalidModException(message: String) : Exception(message)

    /**
     * Set when the game couldn't start with the enabled mods and turned them
     * all off to start without them; shown in the mods panel.
     */
    @JvmStatic
    var startupError: String? = null

    private val modDir: Path get() = PlatformSpecific.INSTANCE.modsDirectory
    private val orderFile: Path get() = modDir.resolve("order.txt")

    /**
     * The installed mods, in load order. Mods in the folder but missing
     * from order.txt are listed (disabled) at the end.
     */
    fun list(): List<Entry> {
        val entries = ArrayList<Entry>()
        if (Files.isRegularFile(orderFile)) {
            for (rawLine in Files.readAllLines(orderFile, StandardCharsets.UTF_8)) {
                val line = rawLine.trim()
                if (line.isEmpty())
                    continue

                // Treat '//name' as a disabled mod only if that mod exists,
                // so ordinary comments aren't shown as mods.
                val enabled = !line.startsWith("//")
                val name = line.removePrefix("//").trim()
                if (name.isEmpty() || !Files.exists(modDir.resolve(name)))
                    continue
                if (entries.none { it.name == name })
                    entries += Entry(name, enabled)
            }
        }

        if (Files.isDirectory(modDir)) {
            Files.list(modDir).use { files ->
                for (file in files.sorted()) {
                    val name = file.fileName.toString()
                    if (name == "order.txt" || entries.any { it.name == name })
                        continue
                    if (Files.isDirectory(file) || isModFileName(name))
                        entries += Entry(name, false)
                }
            }
        }

        return entries
    }

    /** Read a mod's metadata, or null if it has none (or can't be read). */
    fun info(name: String): Info? {
        val path = modDir.resolve(name)
        return try {
            val bytes = if (Files.isDirectory(path)) {
                val file = path.resolve("mod-appendix/metadata.xml")
                if (!Files.isRegularFile(file)) return null
                Files.readAllBytes(file)
            } else {
                ZipFile(path.toFile()).use { zip ->
                    val entry = zip.getEntry("mod-appendix/metadata.xml") ?: return null
                    zip.getInputStream(entry).use { it.readBytes() }
                }
            }
            val root = SafeXML.builder().build(ByteArrayInputStream(bytes)).rootElement
            fun text(tag: String): String? = root.getChildText(tag)
                ?.lines()?.joinToString("\n") { it.trim() }?.trim()?.ifEmpty { null }
            Info(text("title"), text("author"), text("version"), text("description"))
        } catch (e: Exception) {
            null
        }
    }

    /** Whether any mod would be loaded at the next start. */
    @JvmStatic
    fun anyEnabled(): Boolean = list().any { it.enabled }

    /** Turn every mod off, keeping them installed and in order. */
    @JvmStatic
    fun disableAll() {
        save(list().map { Entry(it.name, false) })
    }

    fun setEnabled(name: String, enabled: Boolean) {
        save(list().map { if (it.name == name) Entry(name, enabled) else it })
    }

    /**
     * Move a mod [by] places in the load order (negative = earlier), like
     * Slipstream's mod list. Mods later in the order are applied on top of
     * earlier ones, so their changes win.
     */
    fun move(name: String, by: Int) {
        val entries = list().toMutableList()
        val from = entries.indexOfFirst { it.name == name }
        if (from < 0) return
        val to = (from + by).coerceIn(0, entries.size - 1)
        if (to == from) return
        entries.add(to, entries.removeAt(from))
        save(entries)
    }

    /**
     * Copy a mod into the mods folder and enable it, at the end of the load
     * order. Returns the name it was saved under.
     */
    fun install(fileName: String, bytes: ByteArray): String {
        val tmp = Files.createTempFile("mod", ".tmp")
        Files.write(tmp, bytes)
        return install(fileName, tmp)
    }

    /** As above, moving [file] (a temporary copy) into the mods folder. */
    fun install(fileName: String, file: Path): String {
        try {
            validate(file)
        } catch (e: Exception) {
            Files.deleteIfExists(file)
            throw e
        }

        // Only keep the file's name: no paths, and nothing that would
        // confuse order.txt.
        var name = fileName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9 ._()+-]"), "_").trim().trimStart('.')
        if (!isModFileName(name))
            name = "${name.ifEmpty { "mod" }}.ftl"

        Files.createDirectories(modDir)
        try {
            Files.move(file, modDir.resolve(name), StandardCopyOption.REPLACE_EXISTING)
        } catch (e: java.io.IOException) {
            // A different filesystem: copy instead
            Files.copy(file, modDir.resolve(name), StandardCopyOption.REPLACE_EXISTING)
            Files.deleteIfExists(file)
        }

        save(list().filter { it.name != name } + Entry(name, true))
        return name
    }

    fun delete(name: String) {
        val remaining = list().filter { it.name != name }
        val file = modDir.resolve(name)
        if (Files.isRegularFile(file))
            Files.delete(file)
        save(remaining)
    }

    private fun save(entries: List<Entry>) {
        Files.createDirectories(modDir)
        val lines = entries.map { if (it.enabled) it.name else "//${it.name}" }
        Files.write(orderFile, lines, StandardCharsets.UTF_8)
    }

    private fun isModFileName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".ftl") || lower.endsWith(".zip")
    }

    /**
     * Check this is a zip with something a Slipstream mod would contain,
     * so picking the wrong file doesn't break the game on the next start.
     */
    private fun validate(file: Path) {
        var anyEntries = false
        var isMod = false
        var needsHyperspace = false
        var usesLua = false
        val xmlErrors = ArrayList<String>()
        try {
            ZipInputStream(Files.newInputStream(file).buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    anyEntries = true
                    val path = entry.name.lowercase()
                    if (path.substringBefore('/') in MOD_FOLDERS)
                        isMod = true
                    if (needsHyperspace(path))
                        needsHyperspace = true
                    if (path.endsWith(".lua"))
                        usesLua = true
                    if (!entry.isDirectory && xmlErrors.isEmpty())
                        checkXml(entry.name, zip)?.let { xmlErrors += it }
                }
            }
        } catch (e: Exception) {
            throw InvalidModException("Not a mod file (not a .ftl or .zip): ${e.message}")
        }

        if (!anyEntries)
            throw InvalidModException("Not a mod file (not a .ftl or .zip)")
        if (!isMod)
            throw InvalidModException("Not an FTL mod (no data, img, audio or fonts folder inside)")
        if (needsHyperspace)
            throw InvalidModException(HYPERSPACE_MESSAGE)
        if (usesLua)
            throw InvalidModException(LUA_MESSAGE)
        xmlErrors.firstOrNull()?.let { throw InvalidModException(it) }
    }

    /**
     * Parse one of the mod's XML files the way the patcher will when the game
     * starts, so a broken file is refused here rather than turning every mod
     * off at the next start. Returns the problem, or null if it's fine (or
     * isn't a file the patcher parses).
     */
    private fun checkXml(entryName: String, stream: InputStream): String? {
        val path = entryName.lowercase()
        if (path.substringBefore('/') != "data")
            return null
        val isAppend = path.endsWith(".xml.append") || path.endsWith(".append.xml")
        if (!isAppend && !(path.endsWith(".xml") && !path.endsWith(".rawappend.xml") && !path.endsWith(".rawclobber.xml")))
            return null

        // parseModdedXML closes what it reads, so hand it a copy of this
        // entry rather than the zip stream itself.
        val bytes = stream.readBytes()
        return try {
            FileSource.parseModdedXML(ByteArrayInputStream(bytes), entryName, isAppend)
            null
        } catch (e: Exception) {
            // The parser's message names the wrapped copy and both parse
            // attempts; keep just the line and the reason.
            val message = e.message ?: e.javaClass.simpleName
            val line = Regex("At line (\\d+)").find(message)?.groupValues?.get(1)
            val reason = message.substringAfterLast(": ").trim()
            "Broken XML in $entryName${line?.let { " (line $it)" } ?: ""}: $reason"
        }
    }

    /**
     * Hyperspace mods (Multiverse, Arsenal+, ...) patch hyperspace.xml, which
     * needs FTL: Hyperspace: it changes the game's code, so they can't work
     * here, and installing one would stop the game starting.
     */
    private fun needsHyperspace(path: String): Boolean {
        val name = path.substringAfterLast('/')
        return name.startsWith("hyperspace.xml") || name.startsWith("hyperspace.append.xml")
    }

    const val HYPERSPACE_MESSAGE = "Needs FTL: Hyperspace (like Multiverse or Arsenal+), which isn't supported."

    /** Lua scripts run under Hyperspace, or patch files in ftlman; neither works here. */
    const val LUA_MESSAGE = "Uses Lua scripts (for FTL: Hyperspace or ftlman), which aren't supported."

    private val MOD_FOLDERS = setOf("data", "img", "audio", "fonts", "mod-appendix")
}
