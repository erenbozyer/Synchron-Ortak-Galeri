package com.example.ortakgaleri.domain.port

/** Client-side generator for ids (e.g. UUID media ids generated before upload). */
fun interface IdGenerator {
    fun newId(): String
}
