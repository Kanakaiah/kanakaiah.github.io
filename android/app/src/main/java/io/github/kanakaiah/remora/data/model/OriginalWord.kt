package io.github.kanakaiah.remora.data.model

data class OriginalWord(
    val english: String,
    val strongsId: String?,
    val entry: StrongsEntry? = null
)
