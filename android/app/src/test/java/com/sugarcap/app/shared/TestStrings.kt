package com.sugarcap.app.shared

import com.sugarcap.app.R
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * JVM 테스트용 [L10n] 조회기. 앱 기본 문구(`src/main/res/values/strings.xml`, 한국어)를 직접 읽는다.
 * 리소스 id → 이름은 `R` 클래스에서 찾는다. 문구가 필요한 테스트는 먼저 [install]을 부른다.
 */
object TestStrings : L10n.Lookup {
    private val document by lazy {
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/values/strings.xml"))
    }

    private val strings: Map<String, String> by lazy {
        val nodes = document.getElementsByTagName("string")
        (0 until nodes.length).associate { index ->
            val element = nodes.item(index) as Element
            element.getAttribute("name") to unescape(element.textContent)
        }
    }

    /** 한국어는 수량 구분이 없어 `other`만 쓴다. */
    private val plurals: Map<String, String> by lazy {
        val nodes = document.getElementsByTagName("plurals")
        (0 until nodes.length).associate { index ->
            val element = nodes.item(index) as Element
            val items = element.getElementsByTagName("item")
            val other = (0 until items.length).map { items.item(it) as Element }.first { it.getAttribute("quantity") == "other" }
            element.getAttribute("name") to unescape(other.textContent)
        }
    }

    private val stringNames: Map<Int, String> by lazy { names(R.string::class.java) }
    private val pluralNames: Map<Int, String> by lazy { names(R.plurals::class.java) }

    fun install() = L10n.install(this)

    override fun text(id: Int, args: Array<out Any>): String {
        val name = stringNames[id] ?: error("R.string에 없는 id: $id")
        val template = strings[name] ?: error("strings.xml에 없는 문구: $name")
        return if (args.isEmpty()) template else String.format(Locale.KOREA, template, *args)
    }

    override fun plural(id: Int, count: Int, args: Array<out Any>): String {
        val name = pluralNames[id] ?: error("R.plurals에 없는 id: $id")
        val template = plurals[name] ?: error("strings.xml에 없는 수량 문구: $name")
        return String.format(Locale.KOREA, template, *args)
    }

    private fun names(type: Class<*>): Map<Int, String> =
        type.fields.associate { it.getInt(null) to it.name }

    /** aapt가 푸는 역슬래시 이스케이프(\n · \' · \" · \\ · \@ · \?). */
    private fun unescape(text: String): String = buildString {
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (char == '\\' && index + 1 < text.length) {
                val next = text[index + 1]
                append(if (next == 'n') '\n' else next)
                index += 2
            } else {
                append(char)
                index += 1
            }
        }
    }
}
