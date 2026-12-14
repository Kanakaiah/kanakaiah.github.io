package io.github.kanakaiah.remora.data.model

data class Book(
    val id: Int,
    val key: String,
    val nameEn: String,
    val nameTe: String,
    val nameTa: String?,
    val testament: String, // "OT" or "NT"
    val section: String,
    val chapters: Int,
    val themeWord: String = "",
    val keyWord: String = "",
    val subtitle: String = ""
)
