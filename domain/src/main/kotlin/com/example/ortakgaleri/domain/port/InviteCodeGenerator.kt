package com.example.ortakgaleri.domain.port

/**
 * Generates candidate invite codes (exactly six digits).
 *
 * The implementation MUST use cryptographically secure randomness
 * (`SecureRandom` on Android), never a predictable/sequential source. The use
 * case validates the format and retries collisions.
 */
fun interface InviteCodeGenerator {
    fun generate(): String
}
