package com.example.paysnap.ui.people

import com.example.paysnap.domain.people.requirePeopleName
import java.util.Locale

/** Delegates acceptance to the existing domain rule; only the explanation is UI-specific. */
internal fun personNameError(name: String): String? = try {
    requirePeopleName(name)
    null
} catch (_: IllegalArgumentException) {
    when {
        name.isBlank() -> "Bir kişi adı yaz."
        name != name.trim() -> "Adın başındaki ve sonundaki boşlukları kaldır."
        else -> "Ad içinde kontrol karakteri kullanma."
    }
}

internal fun avatarColorIndex(id: String, paletteSize: Int = 6): Int {
    require(paletteSize > 0)
    return Math.floorMod(id.hashCode(), paletteSize)
}

internal fun personInitials(name: String): String {
    val words = name.split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return "?"
    val chosen = if (words.size == 1) words else listOf(words.first(), words.last())
    return chosen.joinToString("") { String(Character.toChars(it.codePointAt(0))) }.uppercase(Locale.forLanguageTag("tr-TR"))
}
