package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.model.InviteCode
import com.example.ortakgaleri.domain.model.Member
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.state.Active
import com.example.ortakgaleri.domain.state.Scheduled
import com.example.ortakgaleri.domain.strategy.AccessDeniedException
import com.example.ortakgaleri.domain.strategy.InviteCodePolicy
import com.example.ortakgaleri.domain.testing.FakeEventRepository
import com.example.ortakgaleri.domain.testing.FakeInviteCodeRepository
import com.example.ortakgaleri.domain.testing.FakeMemberRepository
import com.example.ortakgaleri.domain.testing.FixedClock
import com.example.ortakgaleri.domain.testing.SequenceInviteCodeGenerator
import com.example.ortakgaleri.domain.testing.expectThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class InviteCodeUseCasesTest {

    private val start: Instant = Instant.parse("2026-11-01T10:00:00Z")
    private val end: Instant = start.plus(Duration.ofHours(4))
    private val expiresAt: Instant = end.plus(Duration.ofHours(24))
    private val now: Instant = start.plus(Duration.ofHours(1))
    private val schedule = EventSchedule(start = start, end = end, expiresAt = expiresAt)

    private fun event(
        id: String = "e1",
        state: com.example.ortakgaleri.domain.state.EventState = Scheduled,
        ownerId: String? = "admin-1",
        inviteCode: String? = null,
    ): Event = Event(
        id = id,
        name = "Trip",
        schedule = schedule,
        state = state,
        ownerId = ownerId,
        inviteCode = inviteCode,
    )

    private fun invite(
        code: String = "123456",
        eventId: String = "e1",
        role: Role = Role.UPLOADER,
        createdAt: Instant = now.minus(Duration.ofMinutes(5)),
        expiresAt: Instant = now.plus(Duration.ofHours(1)),
        maxUses: Int = 1,
        usedCount: Int = 0,
        failedAttempts: Int = 0,
        revokedAt: Instant? = null,
        lockedUntil: Instant? = null,
    ): InviteCode = InviteCode(
        code = code,
        eventId = eventId,
        role = role,
        createdAt = createdAt,
        expiresAt = expiresAt,
        maxUses = maxUses,
        usedCount = usedCount,
        failedAttempts = failedAttempts,
        revokedAt = revokedAt,
        lockedUntil = lockedUntil,
    )

    private class Fixture(
        val clock: FixedClock,
        val events: FakeEventRepository,
        val members: FakeMemberRepository,
        val invites: FakeInviteCodeRepository,
    )

    private fun fixture(
        event: Event = event(inviteCode = "123456"),
        invite: InviteCode? = invite(),
        now: Instant = this.now,
        configureMembers: FakeMemberRepository.() -> Unit = {},
    ): Fixture {
        val clock = FixedClock(now)
        val events = FakeEventRepository(listOf(event))
        val members = FakeMemberRepository().apply(configureMembers)
        val invites = FakeInviteCodeRepository().apply {
            invite?.let { save(it) }
        }
        return Fixture(clock, events, members, invites)
    }

    private fun createUseCase(
        fx: Fixture,
        generator: SequenceInviteCodeGenerator = SequenceInviteCodeGenerator(listOf("654321")),
    ) = CreateInviteCodeUseCase(
        clock = fx.clock,
        eventRepository = fx.events,
        memberRepository = fx.members,
        inviteCodeRepository = fx.invites,
        generator = generator,
    )

    private fun validateUseCase(fx: Fixture) = ValidateInviteCodeUseCase(
        clock = fx.clock,
        eventRepository = fx.events,
        memberRepository = fx.members,
        inviteCodeRepository = fx.invites,
    )

    private fun revokeUseCase(fx: Fixture) = RevokeInviteCodeUseCase(
        clock = fx.clock,
        eventRepository = fx.events,
        memberRepository = fx.members,
        inviteCodeRepository = fx.invites,
    )

    // --- Create ---

    @Test
    fun createPersistsSixDigitCodeOnEventWithTtlUsesAndRole() {
        val fx = fixture(
            event = event(ownerId = "admin-1"),
            invite = null,
            configureMembers = {
                add("e1", Member("admin-1", "Admin", Role.ADMIN))
            },
        )

        val code = createUseCase(fx).execute(
            CreateInviteCodeRequest(
                eventId = "e1",
                actorId = "admin-1",
                role = Role.UPLOADER,
                ttl = Duration.ofHours(2),
                maxUses = 3,
            ),
        )

        assertEquals("654321", code.code)
        assertTrue(InviteCode.isValidFormat(code.code))
        assertEquals("e1", code.eventId)
        assertEquals(Role.UPLOADER, code.role)
        assertEquals(now, code.createdAt)
        assertEquals(now.plus(Duration.ofHours(2)), code.expiresAt)
        assertEquals(3, code.maxUses)
        assertEquals(0, code.usedCount)
        assertEquals(code, fx.invites.findByCode("654321"))
        assertEquals("654321", fx.events.findById("e1")!!.inviteCode)
    }

    @Test
    fun eventOwnerIsAdminAndMayCreateEvenWithoutMemberRow() {
        val fx = fixture(event = event(ownerId = "owner-1"), invite = null)

        val code = createUseCase(fx).execute(CreateInviteCodeRequest("e1", "owner-1"))

        assertEquals("654321", code.code)
        assertEquals("654321", fx.events.findById("e1")!!.inviteCode)
    }

    @Test
    fun createSkipsCollidingCodes() {
        val fx = fixture(event = event(ownerId = "admin-1"), invite = null)
        fx.invites.save(invite(code = "111111", eventId = "other-event"))
        val generator = SequenceInviteCodeGenerator(listOf("111111", "222222"))

        val code = createUseCase(fx, generator).execute(
            CreateInviteCodeRequest("e1", "admin-1"),
        )

        assertEquals("222222", code.code)
        // The colliding code belonging to the other event is left untouched.
        assertEquals("other-event", fx.invites.findByCode("111111")!!.eventId)
        assertEquals("e1", fx.invites.findByCode("222222")!!.eventId)
    }

    @Test
    fun createGivesUpAfterRepeatedCollisions() {
        val fx = fixture(event = event(ownerId = "admin-1"), invite = null)
        fx.invites.save(invite(code = "111111", eventId = "other-event"))
        val useCase = CreateInviteCodeUseCase(
            clock = fx.clock,
            eventRepository = fx.events,
            memberRepository = fx.members,
            inviteCodeRepository = fx.invites,
            generator = SequenceInviteCodeGenerator(listOf("111111")),
            maxGenerationAttempts = 3,
        )

        expectThrows<InviteCodeCreationException> {
            useCase.execute(CreateInviteCodeRequest("e1", "admin-1"))
        }
        assertNull(fx.events.findById("e1")!!.inviteCode)
    }

    @Test
    fun createRevokesPreviousActiveCodeOfSameEvent() {
        val old = invite(code = "111111")
        val fx = fixture(
            event = event(ownerId = "admin-1", inviteCode = "111111"),
            invite = old,
        )

        val newCode = createUseCase(fx).execute(
            CreateInviteCodeRequest("e1", "admin-1"),
        )

        assertEquals("654321", newCode.code)
        assertNotNull(fx.invites.findByCode("111111")!!.revokedAt)
        assertEquals("654321", fx.events.findById("e1")!!.inviteCode)
    }

    @Test
    fun createRejectsNonAdminActor() {
        val fx = fixture(
            event = event(ownerId = "admin-1"),
            invite = null,
            configureMembers = {
                add("e1", Member("uploader-1", "Uploader", Role.UPLOADER))
            },
        )

        expectThrows<AccessDeniedException> {
            createUseCase(fx).execute(CreateInviteCodeRequest("e1", "uploader-1"))
        }
        assertNull(fx.events.findById("e1")!!.inviteCode)
        assertTrue(fx.invites.codes.isEmpty())
    }

    @Test
    fun createRejectsAdminGrantAndMalformedGeneratorOutput() {
        val fx = fixture(event = event(ownerId = "admin-1"), invite = null)

        expectThrows<IllegalArgumentException> {
            createUseCase(fx).execute(
                CreateInviteCodeRequest("e1", "admin-1", role = Role.ADMIN),
            )
        }
        expectThrows<InviteCodeCreationException> {
            createUseCase(
                fx,
                SequenceInviteCodeGenerator(listOf("12345")),
            ).execute(CreateInviteCodeRequest("e1", "admin-1"))
        }
        assertNull(fx.events.findById("e1")!!.inviteCode)
    }

    // --- Validate ---

    @Test
    fun validCodeAddsGuestMemberAndConsumesOneUse() {
        val fx = fixture(
            event = event(state = Scheduled, inviteCode = "123456"),
            invite = invite(maxUses = 2),
        )

        val result = validateUseCase(fx).execute(
            JoinEventRequest(code = "123456", memberId = "guest-1", displayName = "Guest"),
        )

        assertEquals("e1", result.event.id)
        assertEquals("guest-1", result.member.id)
        assertEquals("Guest", result.member.displayName)
        assertEquals(Role.UPLOADER, result.member.role)
        assertTrue(result.member.isGuest)
        assertEquals(1, result.inviteCode.usedCount)
        assertEquals("guest-1", fx.members.findById("e1", "guest-1")?.id)
        assertEquals(1, fx.invites.findByCode("123456")!!.usedCount)
    }

    @Test
    fun viewerInviteAddsViewerMember() {
        val fx = fixture(
            event = event(state = Active, inviteCode = "123456"),
            invite = invite(role = Role.VIEWER),
        )

        val result = validateUseCase(fx).execute(
            JoinEventRequest("123456", "guest-2", "Viewer"),
        )

        assertEquals(Role.VIEWER, result.member.role)
        assertEquals(Role.VIEWER, fx.members.findById("e1", "guest-2")!!.role)
    }

    @Test
    fun multiUseCodeStopsAtMaxUsesAndCountsTheRejectedAttempt() {
        val fx = fixture(
            event = event(inviteCode = "123456"),
            invite = invite(maxUses = 2),
        )
        val useCase = validateUseCase(fx)

        useCase.execute(JoinEventRequest("123456", "guest-1", "Guest 1"))
        useCase.execute(JoinEventRequest("123456", "guest-2", "Guest 2"))
        expectThrows<InvalidInviteCodeException> {
            useCase.execute(JoinEventRequest("123456", "guest-3", "Guest 3"))
        }

        val stored = fx.invites.findByCode("123456")!!
        assertEquals(2, stored.usedCount)
        assertFalse(stored.hasRemainingUses())
        assertEquals(1, stored.failedAttempts)
        assertNull(fx.members.findById("e1", "guest-3"))
    }

    @Test
    fun missingCodeIsRejectedWithOpaqueError() {
        val fx = fixture(event = event(inviteCode = "123456"), invite = invite())

        val error = expectThrows<InvalidInviteCodeException> {
            validateUseCase(fx).execute(JoinEventRequest("999999", "guest-1", "Guest"))
        }

        assertEquals("Invite code is invalid or expired", error.message)
        assertNull(fx.members.findById("e1", "guest-1"))
    }

    @Test
    fun expiredCodeIsRejectedAtExpiryBoundaryAndCountsFailure() {
        val fx = fixture(
            event = event(inviteCode = "123456"),
            invite = invite(expiresAt = now),
            now = now,
        )

        val error = expectThrows<InvalidInviteCodeException> {
            validateUseCase(fx).execute(JoinEventRequest("123456", "guest-1", "Guest"))
        }

        assertEquals("Invite code is invalid or expired", error.message)
        assertEquals(1, fx.invites.findByCode("123456")!!.failedAttempts)
        assertNull(fx.members.findById("e1", "guest-1"))
    }

    @Test
    fun revokedCodeIsRejected() {
        val fx = fixture(
            event = event(inviteCode = "123456"),
            invite = invite(revokedAt = now.minusSeconds(1)),
        )

        expectThrows<InvalidInviteCodeException> {
            validateUseCase(fx).execute(JoinEventRequest("123456", "guest-1", "Guest"))
        }
        assertNull(fx.members.findById("e1", "guest-1"))
    }

    @Test
    fun codeIsRejectedWhenEventReachesEndedBoundary() {
        val fx = fixture(
            event = event(state = Active, inviteCode = "123456"),
            invite = invite(expiresAt = end.plus(Duration.ofHours(24))),
            now = end,
        )

        expectThrows<InvalidInviteCodeException> {
            validateUseCase(fx).execute(JoinEventRequest("123456", "guest-1", "Guest"))
        }
        assertEquals(1, fx.invites.findByCode("123456")!!.failedAttempts)
        assertNull(fx.members.findById("e1", "guest-1"))
    }

    @Test
    fun fiveFailedAttemptsLockCodeAndLockExpiresAfterFifteenMinutes() {
        val exhausted = invite(
            code = "123456",
            maxUses = 1,
            usedCount = 1,
        )
        val fx = fixture(event = event(inviteCode = "123456"), invite = exhausted)
        val useCase = validateUseCase(fx)

        repeat(InviteCodePolicy.MAX_FAILED_ATTEMPTS) {
            expectThrows<InvalidInviteCodeException> {
                useCase.execute(JoinEventRequest("123456", "guest-$it", "Guest"))
            }
        }
        val locked = fx.invites.findByCode("123456")!!
        assertEquals(InviteCodePolicy.MAX_FAILED_ATTEMPTS, locked.failedAttempts)
        assertEquals(now.plus(InviteCodePolicy.LOCKOUT_DURATION), locked.lockedUntil)
    }

    @Test
    fun lockedCodeIsRejectedWithoutCountingAndWorksAfterLockout() {
        val fx = fixture(
            event = event(inviteCode = "654321"),
            invite = invite(
                code = "654321",
                failedAttempts = InviteCodePolicy.MAX_FAILED_ATTEMPTS,
                lockedUntil = now.plus(InviteCodePolicy.LOCKOUT_DURATION),
            ),
        )
        val useCase = validateUseCase(fx)

        expectThrows<InvalidInviteCodeException> {
            useCase.execute(JoinEventRequest("654321", "guest-1", "Guest"))
        }
        assertEquals(
            InviteCodePolicy.MAX_FAILED_ATTEMPTS,
            fx.invites.findByCode("654321")!!.failedAttempts,
        )
        assertNull(fx.members.findById("e1", "guest-1"))

        fx.clock.advanceBy(InviteCodePolicy.LOCKOUT_DURATION)
        val result = useCase.execute(JoinEventRequest("654321", "guest-1", "Guest"))

        assertEquals(1, result.inviteCode.usedCount)
        assertEquals(0, result.inviteCode.failedAttempts)
        assertNull(result.inviteCode.lockedUntil)
        assertNotNull(fx.members.findById("e1", "guest-1"))
    }

    // --- Revoke ---

    @Test
    fun adminRevocationMarksRecordAndBlocksLaterValidation() {
        val fx = fixture(
            event = event(ownerId = "admin-1", inviteCode = "123456"),
            invite = invite(),
            configureMembers = {
                add("e1", Member("admin-1", "Admin", Role.ADMIN))
            },
        )
        val revoke = revokeUseCase(fx)

        val revoked = revoke.execute(eventId = "e1", actorId = "admin-1", code = "123456")

        assertEquals(now, revoked.revokedAt)
        assertNull(fx.events.findById("e1")!!.inviteCode)
        assertTrue(fx.invites.findByCode("123456")!!.isRevoked())

        expectThrows<InvalidInviteCodeException> {
            validateUseCase(fx).execute(JoinEventRequest("123456", "guest-1", "Guest"))
        }
        // Idempotent second revoke keeps the first timestamp.
        val again = revoke.execute("e1", "admin-1", "123456")
        assertEquals(now, again.revokedAt)
    }

    @Test
    fun nonAdminCannotRevokeCode() {
        val fx = fixture(
            event = event(ownerId = "admin-1", inviteCode = "123456"),
            invite = invite(),
            configureMembers = {
                add("e1", Member("uploader-1", "Uploader", Role.UPLOADER))
            },
        )

        expectThrows<AccessDeniedException> {
            revokeUseCase(fx).execute("e1", "uploader-1", "123456")
        }
        assertNull(fx.invites.findByCode("123456")!!.revokedAt)
        assertEquals("123456", fx.events.findById("e1")!!.inviteCode)
    }
}
