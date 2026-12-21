package com.example.ortakgaleri.data.proxy

import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.port.MediaStorage
import com.example.ortakgaleri.domain.state.EventState
import com.example.ortakgaleri.domain.strategy.AccessControlPolicy

/**
 * **Protection Proxy** — rol tabanlı istemci taraflı erişim koruması.
 *
 * `MediaStorage` portunu sarar ve `AccessControlPolicy` ile:
 * - `upload` → `UPLOAD` (rol + varsa etkinlik durumu `canUpload`),
 * - `download` → `DOWNLOAD` (rol + varsa etkinlik durumu `canDownload`),
 * - `delete` → `DELETE` (rol),
 * - `exists` → yalnızca varlık sorgusu (içerik döndürmez, engellenmez).
 *
 * **GÜVENLİK NOTU (§10):** Bu gerçek güvenlik DEĞİLDİR; istemci tarafında iyi bir Protection
 * Proxy örneğidir ve UX içindir. Gerçek yetki kontrolü sunucuda (ör. Supabase RLS/policy)
 * uygulanmalıdır. İstemci kodunu değiştiren biri bu kontrolü atlayabilir.
 */
class AccessControlProxy(
    private val delegate: MediaStorage,
    val role: Role,
    val eventState: EventState? = null,
    private val policy: AccessControlPolicy = AccessControlPolicy(),
) : MediaStorage {

    fun canUpload(): Boolean = policy.canUpload(role, eventState)

    fun canDownload(): Boolean = policy.canDownload(role, eventState)

    fun canDelete(): Boolean = policy.canDelete(role)

    override fun upload(key: String, bytes: ByteArray): String {
        policy.requireUpload(role, eventState)
        return delegate.upload(key, bytes)
    }

    override fun download(key: String): ByteArray {
        policy.requireDownload(role, eventState)
        return delegate.download(key)
    }

    override fun delete(key: String) {
        policy.requireDelete(role)
        delegate.delete(key)
    }

    override fun exists(key: String): Boolean = delegate.exists(key)

    /** Aynı gerçek nesne için farklı rol/durumla yeni bir koruma proxy'si üretir. */
    fun withRole(newRole: Role, newEventState: EventState? = eventState): AccessControlProxy =
        AccessControlProxy(delegate, newRole, newEventState, policy)
}
