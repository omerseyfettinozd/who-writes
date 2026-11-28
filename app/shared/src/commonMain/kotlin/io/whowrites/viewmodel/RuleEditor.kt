package io.whowrites.viewmodel

import io.whowrites.core.CoreApi
import io.whowrites.core.JsonRpcCodec
import io.whowrites.model.Rule
import io.whowrites.model.RuleMode
import io.whowrites.model.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

data class RuleKey(
    val groupId: String = "",
    val contactId: String = "",
) {
    fun storageKey(): String = "$groupId|$contactId"
}

@Serializable
data class MutedRuleSnapshot(
    val mode: String,
    val vip: Boolean = false,
)

enum class ModeSource {
    OWN_RULE,
    GROUP_RULE,
    CONTACT_RULE,
    DEFAULT_DM,
    DEFAULT_GROUP,
}

data class ResolvedRuleMode(
    val selectedMode: String,
    val hasOwnRule: Boolean,
    val source: ModeSource,
    val vip: Boolean,
    val rule: Rule?,
)

data class RuleStoreState(
    val rulesByKey: Map<RuleKey, Rule> = emptyMap(),
    val settings: Settings = Settings(),
    val pendingKeys: Set<RuleKey> = emptySet(),
    val isLoaded: Boolean = false,
    val error: String? = null,
) {
    val rules: List<Rule>
        get() = rulesByKey.values.toList()

    fun resolve(
        groupId: String = "",
        contactId: String = "",
        isGroupChat: Boolean = groupId.isNotBlank(),
    ): ResolvedRuleMode = RuleEditor.resolve(
        rulesByKey = rulesByKey,
        settings = settings,
        groupId = groupId,
        contactId = contactId,
        isGroupChat = isGroupChat,
    )
}

/**
 * Single shared source of truth for notification rules and default mode resolution.
 *
 * Updates apply optimistically and carry a per-target sequence number so out-of-order RPC
 * responses never overwrite a newer edit; failed mutations roll back to the last confirmed
 * server state only if no newer edit has superseded them.
 */
class RuleEditor(
    private val api: CoreApi,
    private val scope: CoroutineScope? = null,
    private val getPreference: (String) -> String? = { null },
    private val setPreference: (String, String?) -> Unit = { _, _ -> },
) {
    private val _state = MutableStateFlow(RuleStoreState())
    val state: StateFlow<RuleStoreState> = _state.asStateFlow()

    private val latestSeqByKey = mutableMapOf<RuleKey, Long>()
    private val confirmedSeqByKey = mutableMapOf<RuleKey, Long>()
    private val confirmedByKey = mutableMapOf<RuleKey, Rule?>()
    private val inflightCountByKey = mutableMapOf<RuleKey, Int>()
    private val mutedPrevious = LinkedHashMap<String, MutedRuleSnapshot?>()
    private val refreshMutex = Mutex()

    init {
        reloadMutedPreviousFromPrefs()
    }

    fun updateSettings(settings: Settings) {
        _state.update { it.copy(settings = settings) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    suspend fun refreshIfNeeded() {
        if (!_state.value.isLoaded) {
            refresh(throwOnError = false)
        }
    }

    suspend fun refresh(throwOnError: Boolean = false, refreshSettings: Boolean = true) {
        refreshMutex.withLock {
            val startSeqs = latestSeqByKey.toMap()
            val fetchedRules = if (throwOnError) {
                api.rulesList().items
            } else {
                safeCall { api.rulesList().items }
                    .onFailure { logCoreError("RuleEditor", "rules.list", it) }
                    .getOrNull()
            }
            val fetchedSettings = if (!refreshSettings) {
                null
            } else if (throwOnError) {
                api.settingsGet()
            } else {
                safeCall { api.settingsGet() }
                    .onFailure { logCoreError("RuleEditor", "settings.get", it) }
                    .getOrNull()
            }
            if (fetchedRules == null && fetchedSettings == null) return

            _state.update { current ->
                val nextMap = HashMap<RuleKey, Rule>()
                if (fetchedRules != null) {
                    val serverByKey = fetchedRules.associateBy { RuleKey(it.groupId, it.contactId) }
                    val allKeys = (serverByKey.keys + current.rulesByKey.keys + confirmedByKey.keys).toSet()
                    for (k in allKeys) {
                        val startSeq = startSeqs[k] ?: 0L
                        val currentSeq = latestSeqByKey[k] ?: 0L
                        val isPending = k in current.pendingKeys || currentSeq != startSeq
                        if (isPending) {
                            current.rulesByKey[k]?.let { nextMap[k] = it }
                        } else {
                            val serverRule = serverByKey[k]
                            confirmedByKey[k] = serverRule
                            if (serverRule != null) nextMap[k] = serverRule
                        }
                    }
                } else {
                    nextMap.putAll(current.rulesByKey)
                }
                current.copy(
                    rulesByKey = nextMap,
                    settings = fetchedSettings ?: current.settings,
                    isLoaded = current.isLoaded || fetchedRules != null,
                    error = if (throwOnError || fetchedRules != null) null else current.error,
                )
            }
        }
    }

    /**
     * Optimistically sets [mode] for `(groupId, contactId)` preserving any existing `vip` flag
     * and persists via `rules.set`. Only the latest edit per target is applied on completion.
     */
    suspend fun setMode(
        groupId: String,
        contactId: String,
        mode: String,
    ): Rule? {
        val key = RuleKey(groupId = groupId, contactId = contactId)
        if (mode != RuleMode.LOG) {
            removeMutedPrevious(key.storageKey())
        }
        val currentState = _state.value
        val currentRule = currentState.rulesByKey[key]
        if (key !in confirmedByKey) {
            confirmedByKey[key] = currentRule
        }
        val optimistic = Rule(
            id = currentRule?.id ?: confirmedByKey[key]?.id,
            groupId = groupId,
            contactId = contactId,
            mode = mode,
            vip = currentRule?.vip ?: false,
        )
        return commitRuleUpdate(key, optimistic)
    }

    /**
     * Remembers the prior rule state (or null when none existed) in [mutedPrevious] and switches
     * the target to `log`. Restored faithfully by [unmute].
     */
    suspend fun mute(groupId: String, contactId: String): Rule? {
        refreshIfNeeded()
        reloadMutedPreviousFromPrefs()
        val key = RuleKey(groupId = groupId, contactId = contactId)
        val storageKey = key.storageKey()
        val currentState = _state.value
        val currentRule = currentState.rulesByKey[key]
        val recordedNewSnapshot = storageKey !in mutedPrevious
        val snapshot = currentRule?.let { MutedRuleSnapshot(mode = it.mode, vip = it.vip) }
        if (recordedNewSnapshot) {
            mutedPrevious[storageKey] = snapshot
            persistMutedPrevious()
        }
        if (key !in confirmedByKey) {
            confirmedByKey[key] = currentRule
        }
        val optimistic = Rule(
            id = currentRule?.id ?: confirmedByKey[key]?.id,
            groupId = groupId,
            contactId = contactId,
            mode = RuleMode.LOG,
            vip = false,
        )
        val saved = commitRuleUpdate(key, optimistic)
        if (saved == null && recordedNewSnapshot) {
            mutedPrevious.remove(storageKey)
            persistMutedPrevious()
        }
        return saved
    }

    /**
     * Restores the exact rule state saved before [mute] (mode + VIP, or deletes the rule when none
     * existed). Falls back to [clear] if no prior snapshot exists.
     */
    suspend fun unmute(groupId: String, contactId: String): Boolean {
        refreshIfNeeded()
        reloadMutedPreviousFromPrefs()
        val key = RuleKey(groupId = groupId, contactId = contactId)
        val storageKey = key.storageKey()
        if (storageKey !in mutedPrevious) {
            return clear(groupId = groupId, contactId = contactId)
        }
        val previous = mutedPrevious.remove(storageKey)
        persistMutedPrevious()
        if (previous == null) {
            val cleared = clear(groupId = groupId, contactId = contactId)
            if (!cleared) {
                mutedPrevious[storageKey] = null
                persistMutedPrevious()
            }
            return cleared
        }
        val currentRule = _state.value.rulesByKey[key]
        if (key !in confirmedByKey) {
            confirmedByKey[key] = currentRule
        }
        val optimistic = Rule(
            id = currentRule?.id ?: confirmedByKey[key]?.id,
            groupId = groupId,
            contactId = contactId,
            mode = previous.mode,
            vip = previous.vip,
        )
        val saved = commitRuleUpdate(key, optimistic)
        if (saved == null) {
            mutedPrevious[storageKey] = previous
            persistMutedPrevious()
            return false
        }
        return true
    }

    /**
     * Optimistically updates `vip` for `(groupId, contactId)`. When no rule exists yet, enabling VIP
     * creates one with the resolved default/inherited mode; disabling VIP deletes the rule if its
     * mode equals that fallback mode so no redundant rule is left behind.
     */
    suspend fun setVip(
        groupId: String,
        contactId: String,
        vip: Boolean,
        isGroupChat: Boolean = groupId.isNotBlank(),
    ): Rule? {
        val key = RuleKey(groupId = groupId, contactId = contactId)
        val currentState = _state.value
        val currentRule = currentState.rulesByKey[key]
        val fallbackMode = resolve(
            rulesByKey = currentState.rulesByKey - key,
            settings = currentState.settings,
            groupId = groupId,
            contactId = contactId,
            isGroupChat = isGroupChat,
        ).selectedMode
        if (!vip) {
            if (currentRule == null) return null
            if (currentRule.mode == fallbackMode) {
                clear(groupId = groupId, contactId = contactId)
                return null
            }
        }
        if (key !in confirmedByKey) {
            confirmedByKey[key] = currentRule
        }
        val mode = currentRule?.mode ?: fallbackMode
        val optimistic = Rule(
            id = currentRule?.id ?: confirmedByKey[key]?.id,
            groupId = groupId,
            contactId = contactId,
            mode = mode,
            vip = vip,
        )
        return commitRuleUpdate(key, optimistic)
    }

    suspend fun toggleVip(
        groupId: String,
        contactId: String,
        isGroupChat: Boolean = groupId.isNotBlank(),
    ): Rule? {
        val key = RuleKey(groupId = groupId, contactId = contactId)
        val currentVip = _state.value.rulesByKey[key]?.vip == true
        return setVip(groupId = groupId, contactId = contactId, vip = !currentVip, isGroupChat = isGroupChat)
    }

    /** Optimistically removes the rule for `(groupId, contactId)` and deletes it on the server. */
    suspend fun clear(groupId: String, contactId: String): Boolean {
        val key = RuleKey(groupId = groupId, contactId = contactId)
        removeMutedPrevious(key.storageKey())
        val currentRule = _state.value.rulesByKey[key]
        val confirmedRule = confirmedByKey[key]
        if (key !in confirmedByKey) {
            confirmedByKey[key] = currentRule
        }
        if (currentRule == null && confirmedRule == null) return false

        val mySeq = beginOptimistic(key = key, nextRule = null)
        val targetId = currentRule?.id ?: confirmedRule?.id
        if (targetId == null) {
            // Rule was only an in-flight creation without a server ID yet; when that create returns
            // its id, `commitRuleUpdate` will see `latestSeqByKey[key] != mySeq` and clean it up.
            endInflight(key)
            if (latestSeqByKey[key] == mySeq) {
                confirmedSeqByKey[key] = maxOf(confirmedSeqByKey[key] ?: 0L, mySeq)
                confirmedByKey[key] = null
                _state.update { s ->
                    s.copy(
                        pendingKeys = if ((inflightCountByKey[key] ?: 0) > 0) s.pendingKeys else s.pendingKeys - key,
                    )
                }
            }
            return true
        }

        val result = try {
            safeCall { api.rulesDelete(targetId) }
        } catch (e: CancellationException) {
            rollbackOnCancel(key, mySeq)
            throw e
        }
        return result.fold(
            onSuccess = {
                endInflight(key)
                if (mySeq > (confirmedSeqByKey[key] ?: 0L)) {
                    confirmedSeqByKey[key] = mySeq
                    confirmedByKey[key] = null
                }
                if (latestSeqByKey[key] == mySeq) {
                    _state.update { s ->
                        s.copy(
                            rulesByKey = s.rulesByKey - key,
                            pendingKeys = if ((inflightCountByKey[key] ?: 0) > 0) s.pendingKeys else s.pendingKeys - key,
                            error = null,
                        )
                    }
                }
                true
            },
            onFailure = { err ->
                endInflight(key)
                if (latestSeqByKey[key] == mySeq) {
                    val rollback = confirmedByKey[key]
                    _state.update { s ->
                        val restored = if (rollback != null) s.rulesByKey + (key to rollback) else s.rulesByKey - key
                        s.copy(
                            rulesByKey = restored,
                            pendingKeys = if ((inflightCountByKey[key] ?: 0) > 0) s.pendingKeys else s.pendingKeys - key,
                            error = err.userFacingError("RuleEditor", "rules.delete"),
                        )
                    }
                }
                false
            },
        )
    }

    suspend fun deleteById(ruleId: String): Boolean {
        val entry = _state.value.rulesByKey.entries.firstOrNull { it.value.id == ruleId }
        if (entry != null) {
            return clear(entry.key.groupId, entry.key.contactId)
        }
        return safeCall { api.rulesDelete(ruleId) }.fold(
            onSuccess = {
                _state.update { it.copy(error = null) }
                true
            },
            onFailure = { err ->
                _state.update { it.copy(error = err.userFacingError("RuleEditor", "rules.delete")) }
                false
            },
        )
    }

    fun launchSetMode(
        groupId: String,
        contactId: String,
        mode: String,
        targetScope: CoroutineScope? = scope,
    ): Job {
        val s = requireScope(targetScope)
        return s.launch(start = CoroutineStart.UNDISPATCHED) {
            setMode(groupId = groupId, contactId = contactId, mode = mode)
        }
    }

    fun launchSetVip(
        groupId: String,
        contactId: String,
        vip: Boolean,
        isGroupChat: Boolean = groupId.isNotBlank(),
        targetScope: CoroutineScope? = scope,
    ): Job {
        val s = requireScope(targetScope)
        return s.launch(start = CoroutineStart.UNDISPATCHED) {
            setVip(groupId = groupId, contactId = contactId, vip = vip, isGroupChat = isGroupChat)
        }
    }

    fun launchToggleVip(
        groupId: String,
        contactId: String,
        isGroupChat: Boolean = groupId.isNotBlank(),
        targetScope: CoroutineScope? = scope,
    ): Job {
        val s = requireScope(targetScope)
        return s.launch(start = CoroutineStart.UNDISPATCHED) {
            toggleVip(groupId = groupId, contactId = contactId, isGroupChat = isGroupChat)
        }
    }

    fun launchClear(
        groupId: String,
        contactId: String,
        targetScope: CoroutineScope? = scope,
    ): Job {
        val s = requireScope(targetScope)
        return s.launch(start = CoroutineStart.UNDISPATCHED) {
            clear(groupId = groupId, contactId = contactId)
        }
    }

    fun launchMute(
        groupId: String,
        contactId: String,
        targetScope: CoroutineScope? = scope,
    ): Job {
        val s = requireScope(targetScope)
        return s.launch(start = CoroutineStart.UNDISPATCHED) {
            mute(groupId = groupId, contactId = contactId)
        }
    }

    fun launchUnmute(
        groupId: String,
        contactId: String,
        targetScope: CoroutineScope? = scope,
    ): Job {
        val s = requireScope(targetScope)
        return s.launch(start = CoroutineStart.UNDISPATCHED) {
            unmute(groupId = groupId, contactId = contactId)
        }
    }

    fun mutedSnapshotFor(groupId: String, contactId: String): MutedRuleSnapshot? =
        mutedPrevious[RuleKey(groupId = groupId, contactId = contactId).storageKey()]

    fun hasMutedSnapshot(groupId: String, contactId: String): Boolean =
        RuleKey(groupId = groupId, contactId = contactId).storageKey() in mutedPrevious

    private fun reloadMutedPreviousFromPrefs() {
        val raw = getPreference(PREF_MUTED_PREVIOUS) ?: return
        mutedPrevious.clear()
        mutedPrevious.putAll(decodeMutedPrevious(raw))
    }

    private fun removeMutedPrevious(storageKey: String) {
        if (mutedPrevious.containsKey(storageKey)) {
            mutedPrevious.remove(storageKey)
            persistMutedPrevious()
        }
    }

    private fun persistMutedPrevious() {
        setPreference(PREF_MUTED_PREVIOUS, encodeMutedPrevious(mutedPrevious))
    }

    fun launchDeleteById(
        ruleId: String,
        targetScope: CoroutineScope? = scope,
    ): Job {
        val s = requireScope(targetScope)
        return s.launch(start = CoroutineStart.UNDISPATCHED) {
            deleteById(ruleId)
        }
    }

    private fun requireScope(targetScope: CoroutineScope?): CoroutineScope =
        targetScope ?: error("RuleEditor requires a CoroutineScope for fire-and-forget operations")

    private suspend fun commitRuleUpdate(key: RuleKey, optimistic: Rule): Rule? {
        val mySeq = beginOptimistic(key = key, nextRule = optimistic)
        val result = try {
            safeCall { api.rulesSet(optimistic) }
        } catch (e: CancellationException) {
            rollbackOnCancel(key, mySeq)
            throw e
        }
        return result.fold(
            onSuccess = { saved ->
                val stillLatest = latestSeqByKey[key] == mySeq
                val desiredAfter = _state.value.rulesByKey[key]
                if (!stillLatest && desiredAfter == null && saved.id != null) {
                    safeCall { api.rulesDelete(saved.id) }
                        .onFailure { logCoreError("RuleEditor", "rules.delete.orphan", it) }
                    endInflight(key)
                    return null
                }
                if (mySeq > (confirmedSeqByKey[key] ?: 0L)) {
                    confirmedSeqByKey[key] = mySeq
                    confirmedByKey[key] = saved
                }
                endInflight(key)
                if (latestSeqByKey[key] == mySeq) {
                    _state.update { s ->
                        s.copy(
                            rulesByKey = s.rulesByKey + (key to saved),
                            pendingKeys = if ((inflightCountByKey[key] ?: 0) > 0) s.pendingKeys else s.pendingKeys - key,
                            error = null,
                        )
                    }
                }
                saved
            },
            onFailure = { err ->
                endInflight(key)
                if (latestSeqByKey[key] == mySeq) {
                    val rollback = confirmedByKey[key]
                    _state.update { s ->
                        val nextMap = if (rollback != null) s.rulesByKey + (key to rollback) else s.rulesByKey - key
                        s.copy(
                            rulesByKey = nextMap,
                            pendingKeys = if ((inflightCountByKey[key] ?: 0) > 0) s.pendingKeys else s.pendingKeys - key,
                            error = err.userFacingError("RuleEditor", "rules.set"),
                        )
                    }
                }
                null
            },
        )
    }

    private fun rollbackOnCancel(key: RuleKey, mySeq: Long) {
        endInflight(key)
        if (latestSeqByKey[key] == mySeq) {
            val rollback = confirmedByKey[key]
            _state.update { s ->
                val restored = if (rollback != null) s.rulesByKey + (key to rollback) else s.rulesByKey - key
                s.copy(
                    rulesByKey = restored,
                    pendingKeys = if ((inflightCountByKey[key] ?: 0) > 0) s.pendingKeys else s.pendingKeys - key,
                )
            }
        }
    }

    private fun beginOptimistic(key: RuleKey, nextRule: Rule?): Long {
        val nextSeq = (latestSeqByKey[key] ?: 0L) + 1L
        latestSeqByKey[key] = nextSeq
        inflightCountByKey[key] = (inflightCountByKey[key] ?: 0) + 1
        _state.update { s ->
            val nextMap = if (nextRule != null) s.rulesByKey + (key to nextRule) else s.rulesByKey - key
            s.copy(
                rulesByKey = nextMap,
                pendingKeys = s.pendingKeys + key,
                error = null,
            )
        }
        return nextSeq
    }

    private fun endInflight(key: RuleKey) {
        val remaining = ((inflightCountByKey[key] ?: 1) - 1).coerceAtLeast(0)
        if (remaining == 0) inflightCountByKey.remove(key) else inflightCountByKey[key] = remaining
    }

    suspend fun find(groupId: String, contactId: String): Rule? {
        refreshIfNeeded()
        return _state.value.rulesByKey[RuleKey(groupId = groupId, contactId = contactId)]
    }

    companion object {
        const val PREF_MUTED_PREVIOUS = "mutedPrevious"

        private val MutedJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = true
        }
        private val MutedMapSerializer = MapSerializer(
            String.serializer(),
            MutedRuleSnapshot.serializer().nullable,
        )

        fun encodeMutedPrevious(map: Map<String, MutedRuleSnapshot?>): String =
            MutedJson.encodeToString(MutedMapSerializer, map)

        fun decodeMutedPrevious(raw: String?): Map<String, MutedRuleSnapshot?> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching { MutedJson.decodeFromString(MutedMapSerializer, raw) }
                .getOrElse { emptyMap() }
        }

        /**
         * Updates [existingRaw] JSON with a snapshot for [storageKey] only if not already recorded,
         * preserving `null` when no rule existed prior to muting.
         */
        fun recordMutedPreviousJson(
            existingRaw: String?,
            storageKey: String,
            previousRule: Rule?,
        ): String {
            val map = decodeMutedPrevious(existingRaw).toMutableMap()
            if (storageKey !in map) {
                map[storageKey] = previousRule?.let { MutedRuleSnapshot(mode = it.mode, vip = it.vip) }
            }
            return encodeMutedPrevious(map)
        }

        /**
         * Single shared pre-selection & effective-mode resolver used across all mode pickers
         * (Feed quick-rule dialog, Feed/Chats long-press menus, Contact Detail, Group Pulse).
         */
        fun resolve(
            rulesByKey: Map<RuleKey, Rule>,
            settings: Settings,
            groupId: String = "",
            contactId: String = "",
            isGroupChat: Boolean = groupId.isNotBlank(),
        ): ResolvedRuleMode {
            val ownRule = rulesByKey[RuleKey(groupId = groupId, contactId = contactId)]
            if (ownRule != null) {
                return ResolvedRuleMode(
                    selectedMode = ownRule.mode,
                    hasOwnRule = true,
                    source = ModeSource.OWN_RULE,
                    vip = ownRule.vip,
                    rule = ownRule,
                )
            }

            if (groupId.isNotBlank() && contactId.isNotBlank()) {
                val groupRule = rulesByKey[RuleKey(groupId = groupId, contactId = "")]
                if (groupRule != null) {
                    return ResolvedRuleMode(
                        selectedMode = groupRule.mode,
                        hasOwnRule = false,
                        source = ModeSource.GROUP_RULE,
                        vip = false,
                        rule = null,
                    )
                }
                if (settings.contactRulesApplyInGroups) {
                    val contactRule = rulesByKey[RuleKey(groupId = "", contactId = contactId)]
                    if (contactRule != null) {
                        return ResolvedRuleMode(
                            selectedMode = contactRule.mode,
                            hasOwnRule = false,
                            source = ModeSource.CONTACT_RULE,
                            vip = false,
                            rule = null,
                        )
                    }
                }
            }

            return if (isGroupChat) {
                ResolvedRuleMode(
                    selectedMode = settings.defaultGroupMode,
                    hasOwnRule = false,
                    source = ModeSource.DEFAULT_GROUP,
                    vip = false,
                    rule = null,
                )
            } else {
                ResolvedRuleMode(
                    selectedMode = settings.defaultDmMode,
                    hasOwnRule = false,
                    source = ModeSource.DEFAULT_DM,
                    vip = false,
                    rule = null,
                )
            }
        }
    }
}
