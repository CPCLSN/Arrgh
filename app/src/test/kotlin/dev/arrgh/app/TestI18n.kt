package dev.arrgh.app

import java.io.File

/** Nei test unitari non c'e' un contesto Android: le frasi si leggono da res/values/strings.xml (italiano). */
object TestI18n {
    private val names: Map<Int, String> by lazy {
        R.string::class.java.fields.filter { it.type == Int::class.javaPrimitiveType }.associate { it.getInt(null) to it.name }
    }
    private val texts: Map<String, String> by lazy {
        val xml = File("src/main/res/values/strings.xml").readText()
        Regex("""<string name="(\w+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).findAll(xml).associate { m ->
            m.groupValues[1] to m.groupValues[2].replace("\\'", "'").replace("\\\"", "\"").replace("\\n", "\n")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        }
    }
    fun install() { trFallback = { id, args -> String.format(texts[names[id]] ?: "?$id", *args) } }
}
