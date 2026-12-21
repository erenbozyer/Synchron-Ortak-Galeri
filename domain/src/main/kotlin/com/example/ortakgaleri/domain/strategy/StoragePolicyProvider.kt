package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.Space
import com.example.ortakgaleri.domain.model.StorageMode

/**
 * DI-bindable provider for storage-mode selection (F3, UC12).
 *
 * Hilt/DI binds this interface to [DefaultStoragePolicyProvider] (or to a
 * configured implementation) so callers never branch on mode with `if/else`.
 * The provider is stateless and returns a policy for a mode or a space.
 */
interface StoragePolicyProvider {
    fun policyFor(mode: StorageMode): StoragePolicy

    /** Resolves the mode persisted on [space]; defaults to temporary. */
    fun policyFor(space: Space): StoragePolicy = policyFor(space.storageMode)
}

/** Default mapping of the two MVP storage modes. */
class DefaultStoragePolicyProvider : StoragePolicyProvider {
    override fun policyFor(mode: StorageMode): StoragePolicy = when (mode) {
        StorageMode.TEMPORARY -> TemporaryPolicy()
        StorageMode.PERMANENT -> PermanentArchive()
    }
}
