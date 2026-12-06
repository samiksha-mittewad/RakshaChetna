package com.rakshachetna.app.domain.model

internal fun isValidContact(name: String, phone: String): Boolean {
    val number = phone.trim()
    return name.isNotBlank() &&
        number.count { it in '0'..'9' } in 7..15 &&
        number.matches(Regex("""\+?[0-9 ().-]+"""))
}
