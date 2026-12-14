package io.github.kanakaiah.remora.data.model

data class Topic(
    val id: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)
