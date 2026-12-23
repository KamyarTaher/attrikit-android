package dev.attrkit.core

/**
 * The user id and the hashes that describe the same person, changed together so that one person's id
 * never leaves with another's hashes. The iOS SDK applies the same rules (IdentityEvidence.swift).
 *
 * [owner] is [ownerOf] the user the hashes belong to. It outlives a sign-out, so the next user is
 * told apart from the same one coming back. Null until a user id claims the hashes.
 */
internal data class UserIdentity(
    val userId: String? = null,
    val hashes: FunnelIdentity = FunnelIdentity(),
    val owner: String? = null,
) {
    /**
     * A null id is a sign-out: the hashes stay, still owned by whoever left. An id of someone else
     * drops them, and an id that follows hashes no one owns claims them.
     */
    fun withUserId(newId: String?): UserIdentity {
        if (newId == null) return copy(userId = null)
        val newOwner = ownerOf(newId)
        val kept = if (owner != null && owner != newOwner) FunnelIdentity() else hashes
        return UserIdentity(newId, kept, newOwner)
    }

    /**
     * After a sign-out, new hashes start the next person's record instead of completing the previous
     * one's, a value both share included.
     */
    fun withHashes(incoming: FunnelIdentity): UserIdentity = when {
        incoming.isEmpty -> this
        userId == null && owner != null -> UserIdentity(hashes = incoming)
        else -> copy(hashes = hashes.merge(incoming))
    }

    /**
     * Someone who had an id has signed out and no one has followed. Their hashes are kept on the
     * device for their return and describe nobody who is present.
     */
    val isSignedOut: Boolean get() = userId == null && owner != null

    /** The hashes a request may carry: those of whoever is present. */
    val presentHashes: FunnelIdentity get() = if (isSignedOut) FunnelIdentity() else hashes

    /**
     * Whether a first-open built for [previous] may describe someone who is no longer present. A
     * person who corrects or completes their own values has not left.
     */
    fun droppedFrom(previous: UserIdentity): Boolean =
        isSignedOut ||
            (previous.owner != null && previous.owner != owner) ||
            previous.hashes.merge(hashes) != hashes

    /** The three keys together, so one write never leaves one person's id beside another's hashes. */
    fun writes(): Map<String, String?> = mapOf(
        StorageKeys.USER_ID to userId,
        StorageKeys.FUNNEL_IDENTITY to hashes.takeUnless { it.isEmpty }?.encode(),
        StorageKeys.FUNNEL_IDENTITY_OWNER to owner,
    )

    companion object {
        /** A record written before owners existed belongs to the id stored with it. */
        fun stored(store: KeyValueStore): UserIdentity {
            val userId = store.get(StorageKeys.USER_ID)
            return UserIdentity(
                userId = userId,
                hashes = FunnelIdentity.decode(store.get(StorageKeys.FUNNEL_IDENTITY)) ?: FunnelIdentity(),
                owner = store.get(StorageKeys.FUNNEL_IDENTITY_OWNER) ?: userId?.let(::ownerOf),
            )
        }

        /**
         * A digest, so a signed-out id is not kept on disk. Null for RevenueCat's anonymous ids, which
         * name no one yet: the account id that follows one is the same person signing up.
         */
        fun ownerOf(userId: String): String? =
            if (userId.startsWith("\$RCAnonymousID:")) null else FunnelIdentity.sha256(userId)
    }
}
