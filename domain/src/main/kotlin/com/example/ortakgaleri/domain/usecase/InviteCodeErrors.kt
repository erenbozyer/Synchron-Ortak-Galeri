package com.example.ortakgaleri.domain.usecase

/** Base exception for invite-code operations. */
sealed class InviteCodeException(message: String) : RuntimeException(message)

/**
 * Deliberately indistinguishable validation failure (§10): missing, expired,
 * revoked, exhausted, locked or wrong-event codes all produce this exact type
 * and message so callers cannot probe whether a code exists.
 */
class InvalidInviteCodeException : InviteCodeException("Invite code is invalid or expired")

/** Generation failed (broken generator or too many collisions). Never includes the code. */
class InviteCodeCreationException(reason: String) : InviteCodeException(reason)
