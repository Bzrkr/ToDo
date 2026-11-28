package com.todomd

object Tags {
    private val TAG_REGEX = Regex("""(?:^|\s)#([A-Za-zА-Яа-яЁё][A-Za-zА-Яа-яЁё0-9_-]*)""")

    fun extract(title: String, note: String = ""): List<String> {
        val seen = LinkedHashSet<String>()
        for (source in listOf(title, note)) {
            if (source.isBlank()) continue
            for (m in TAG_REGEX.findAll(source)) {
                val tag = m.groupValues[1].lowercase()
                if (tag.isNotEmpty()) seen.add(tag)
            }
        }
        return seen.toList()
    }

    fun parseRaw(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(',').mapNotNull { it.trim().takeIf(String::isNotEmpty) }
    }
}
