package io.whowrites.viewmodel

import io.whowrites.core.CoreApi
import io.whowrites.model.Rule
import io.whowrites.model.RuleMode

/**
 * Shared read-modify-write helper for notification rules (contact / group / participant targets).
 * `rules.set` is keyed by `(groupId, contactId)`; the existing rule id is reused when present.
 */
class RuleEditor(private val api: CoreApi) {

    suspend fun find(groupId: String, contactId: String): Rule? =
        api.rulesList().items.firstOrNull { it.groupId == groupId && it.contactId == contactId }

    suspend fun setMode(groupId: String, contactId: String, mode: String): Rule {
        val existing = find(groupId, contactId)
        return api.rulesSet(
            Rule(
                id = existing?.id,
                groupId = groupId,
                contactId = contactId,
                mode = mode,
                vip = existing?.vip ?: false,
            ),
        )
    }

    suspend fun setVip(groupId: String, contactId: String, vip: Boolean, isGroupChat: Boolean): Rule {
        val existing = find(groupId, contactId)
        val mode = existing?.mode ?: runCatching {
            val s = api.settingsGet()
            if (isGroupChat) s.defaultGroupMode else s.defaultDmMode
        }.getOrDefault(if (isGroupChat) RuleMode.GHOST else RuleMode.ALL)
        return api.rulesSet(
            Rule(
                id = existing?.id,
                groupId = groupId,
                contactId = contactId,
                mode = mode,
                vip = vip,
            ),
        )
    }

    /** Deletes the rule for the target, returning true when one existed. */
    suspend fun clear(groupId: String, contactId: String): Boolean {
        val id = find(groupId, contactId)?.id ?: return false
        api.rulesDelete(id)
        return true
    }
}
