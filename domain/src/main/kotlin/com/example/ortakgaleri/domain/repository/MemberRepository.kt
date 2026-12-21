package com.example.ortakgaleri.domain.repository

import com.example.ortakgaleri.domain.model.Member
import com.example.ortakgaleri.domain.model.Role

/** Persistence port for space membership and roles (F1). */
interface MemberRepository {
    fun add(spaceId: String, member: Member)
    fun findBySpace(spaceId: String): List<Member>
    fun findById(spaceId: String, memberId: String): Member?
    fun updateRole(spaceId: String, memberId: String, role: Role)
    fun remove(spaceId: String, memberId: String)
}
