package com.example.ortakgaleri.domain.model

/**
 * Storage mode selected when a folder or event room is created (F3).
 *
 * The mode is persisted on the [Space] so later uploads and cleanup can resolve
 * the same [com.example.ortakgaleri.domain.strategy.StoragePolicy] without
 * re-asking the user.
 */
enum class StorageMode {
    /** Time-limited storage: folders expire after 72h, events after end + 24h. */
    TEMPORARY,

    /** Permanent archive: files never expire and rooms never become `Expired`. */
    PERMANENT,
}
