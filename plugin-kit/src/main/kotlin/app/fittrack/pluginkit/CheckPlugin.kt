package app.fittrack.pluginkit

import app.fittrack.content.ContentPack
import app.fittrack.plugin.I18n
import java.io.File
import kotlin.system.exitProcess

/** Command line version of the checks the app runs before installing: files or folders of `.fittrack` plugins and language packs. */
fun main(args: Array<String>) {
    I18n.use(I18n.Language.EN)
    val files = args.map(::File).flatMap { f -> if (f.isDirectory) f.listFiles().orEmpty().filter { it.extension == ContentPack.EXTENSION }.sorted() else listOf(f) }
    if (files.isEmpty()) { println("No .fittrack files found."); exitProcess(2) }
    val good = files.map(::report).all { it }
    if (!good) exitProcess(1)
}

private fun report(file: File): Boolean {
    println("\n${file.path}")
    val pack = try { ContentPack.parse(file.readText()) } catch (e: Exception) { println("  FAIL  ${e.message}"); return false }
    val r = when {
        pack.isPlugin -> PluginConformance.check(pack)
        pack.isLanguagePack -> LanguageConformance.check(pack)
        else -> { println("  FAIL  This is a content pack, not a plugin or language pack"); return false }
    }
    r.checks.forEach { c ->
        println("  ${if (c.passed) "ok  " else "FAIL"}  ${c.title} [${c.id}]")
        c.problems.forEach { println("          $it") }
    }
    r.advice.forEach { println("  note  $it") }
    println(if (r.passed) "  Conforms: the app will install it." else "  Does not conform: the app will refuse it.")
    return r.passed
}
