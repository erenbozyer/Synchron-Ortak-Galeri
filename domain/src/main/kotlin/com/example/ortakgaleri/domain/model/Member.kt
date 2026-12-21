package com.example.ortakgaleri.domain.model

data class Member(
    val id: String,
    val displayName: String,
    val role: Role,
    val isGuest: Boolean = false,
)
