package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.state.EventState

/** Actions protected by role-based access control. */
enum class AccessAction {
    UPLOAD,
    DELETE,
    DOWNLOAD,
    MANAGE_MEMBERS,
    CREATE_EVENT,
}

class AccessDeniedException(
    val action: AccessAction,
    val role: Role,
) : RuntimeException("Role $role is not allowed to perform $action")

/**
 * Pure authorization policy shared by the `AccessControlProxy` in `:app`.
 *
 * Role matrix:
 *  - ADMIN: everything.
 *  - UPLOADER: upload + download.
 *  - VIEWER: download only (cannot upload, delete, manage members or create events).
 *
 * When an [EventState] is supplied, state capabilities are AND-ed with the role
 * (e.g. a viewer of an [com.example.ortakgaleri.domain.state.Expired] room cannot download).
 *
 * Note: this is client-side protection proxy policy, not server-side security.
 */
class AccessControlPolicy {

    fun canPerform(role: Role, action: AccessAction): Boolean = when (role) {
        Role.ADMIN -> true
        Role.UPLOADER -> action == AccessAction.UPLOAD || action == AccessAction.DOWNLOAD
        Role.VIEWER -> action == AccessAction.DOWNLOAD
    }

    fun canUpload(role: Role, state: EventState? = null): Boolean =
        canPerform(role, AccessAction.UPLOAD) && (state?.canUpload() ?: true)

    fun canDownload(role: Role, state: EventState? = null): Boolean =
        canPerform(role, AccessAction.DOWNLOAD) && (state?.canDownload() ?: true)

    fun canDelete(role: Role): Boolean = canPerform(role, AccessAction.DELETE)

    fun canManageMembers(role: Role): Boolean = canPerform(role, AccessAction.MANAGE_MEMBERS)

    fun canCreateEvent(role: Role): Boolean = canPerform(role, AccessAction.CREATE_EVENT)

    fun requireUpload(role: Role, state: EventState? = null) {
        if (!canUpload(role, state)) throw AccessDeniedException(AccessAction.UPLOAD, role)
    }

    fun requireDownload(role: Role, state: EventState? = null) {
        if (!canDownload(role, state)) throw AccessDeniedException(AccessAction.DOWNLOAD, role)
    }

    fun requireDelete(role: Role) {
        if (!canDelete(role)) throw AccessDeniedException(AccessAction.DELETE, role)
    }

    fun require(role: Role, action: AccessAction) {
        if (!canPerform(role, action)) throw AccessDeniedException(action, role)
    }
}
