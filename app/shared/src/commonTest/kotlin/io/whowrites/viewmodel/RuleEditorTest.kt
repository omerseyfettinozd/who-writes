package io.whowrites.viewmodel

import io.whowrites.core.CoreApi
import io.whowrites.core.JsonRpcCodec
import io.whowrites.core.RpcException
import io.whowrites.model.ChatSummary
import io.whowrites.model.ContactStats
import io.whowrites.model.ListResult
import io.whowrites.model.OkResult
import io.whowrites.model.Rule
import io.whowrites.model.RuleMode
import io.whowrites.model.Session
import io.whowrites.model.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RuleEditorTest {

    private val json = JsonRpcCodec.DefaultJson
    private val contactId = "905551112233@s.whatsapp.net"
    private val groupId = "1203630001@g.us"

    @Test
    fun outOfOrderResponsesKeepLatestResultAndIgnoreStaleResponse() = runTest {
        val fake = FakeCoreClient()
        val firstGate = CompletableDeferred<Unit>()
        var callCount = 0

        fake.onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult())
        }
        fake.onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings(defaultDmMode = RuleMode.ALL))
        }
        fake.onCall("rules.set") { params ->
            callCount++
            val myCall = callCount
            val obj = params as JsonObject
            if (myCall == 1) {
                firstGate.await()
            }
            val rule = Rule(
                id = "r1",
                groupId = obj["groupId"]!!.jsonPrimitive.content,
                contactId = obj["contactId"]!!.jsonPrimitive.content,
                mode = obj["mode"]!!.jsonPrimitive.content,
                vip = obj["vip"]?.jsonPrimitive?.content == "true",
            )
            json.encodeToJsonElement(Rule.serializer(), rule)
        }

        val editor = RuleEditor(api = CoreApi(fake), scope = backgroundScope)
        editor.refresh()

        // 1st call sets vip = true (suspended on firstGate)
        editor.launchSetVip(groupId = "", contactId = contactId, vip = true, isGroupChat = false)
        assertTrue(editor.state.value.resolve(contactId = contactId, isGroupChat = false).vip)
        runCurrent()

        // 2nd call flips vip = false and finishes first
        editor.launchSetVip(groupId = "", contactId = contactId, vip = false, isGroupChat = false)
        assertFalse(editor.state.value.resolve(contactId = contactId, isGroupChat = false).vip)
        runCurrent()
        assertFalse(editor.state.value.resolve(contactId = contactId, isGroupChat = false).vip)

        // Release stale 1st call returning vip = true -> must NOT overwrite newer vip = false
        firstGate.complete(Unit)
        runCurrent()

        val resolved = editor.state.value.resolve(contactId = contactId, isGroupChat = false)
        assertFalse(resolved.vip)
        assertEquals(RuleMode.ALL, resolved.selectedMode)
    }

    @Test
    fun outOfOrderModeChangeIgnoresStaleErrorAndStaleResult() = runTest {
        val fake = FakeCoreClient()
        val firstGate = CompletableDeferred<Unit>()
        var callCount = 0

        fake.onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult())
        }
        fake.onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings(defaultDmMode = RuleMode.ALL))
        }
        fake.onCall("rules.set") { params ->
            callCount++
            val myCall = callCount
            val obj = params as JsonObject
            if (myCall == 1) {
                firstGate.await()
                throw RpcException(1003, "stale failure")
            }
            val rule = Rule(
                id = "r1",
                groupId = obj["groupId"]!!.jsonPrimitive.content,
                contactId = obj["contactId"]!!.jsonPrimitive.content,
                mode = obj["mode"]!!.jsonPrimitive.content,
                vip = obj["vip"]?.jsonPrimitive?.content == "true",
            )
            json.encodeToJsonElement(Rule.serializer(), rule)
        }

        val editor = RuleEditor(api = CoreApi(fake), scope = backgroundScope)
        editor.refresh()

        editor.launchSetMode(groupId = "", contactId = contactId, mode = RuleMode.GHOST)
        assertEquals(RuleMode.GHOST, editor.state.value.resolve(contactId = contactId, isGroupChat = false).selectedMode)
        runCurrent()

        editor.launchSetMode(groupId = "", contactId = contactId, mode = RuleMode.LOG)
        runCurrent()
        assertEquals(RuleMode.LOG, editor.state.value.resolve(contactId = contactId, isGroupChat = false).selectedMode)

        // Stale call fails -> must not roll back or surface stale error
        firstGate.complete(Unit)
        runCurrent()

        assertEquals(RuleMode.LOG, editor.state.value.resolve(contactId = contactId, isGroupChat = false).selectedMode)
        assertNull(editor.state.value.error)
    }

    @Test
    fun failedMutationRollsBackOptimisticStateToLastConfirmed() = runTest {
        val fake = FakeCoreClient()
        val failGate = CompletableDeferred<Unit>()
        var failNext = false
        val initialRule = Rule(id = "r1", groupId = "", contactId = contactId, mode = RuleMode.GHOST, vip = true)

        fake.onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult(items = listOf(initialRule)))
        }
        fake.onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings(defaultDmMode = RuleMode.ALL))
        }
        fake.onCall("rules.set") { params ->
            if (failNext) {
                failGate.await()
                throw RpcException(1003, "network down")
            }
            val obj = params as JsonObject
            json.encodeToJsonElement(
                Rule.serializer(),
                Rule(
                    id = "r1",
                    groupId = obj["groupId"]!!.jsonPrimitive.content,
                    contactId = obj["contactId"]!!.jsonPrimitive.content,
                    mode = obj["mode"]!!.jsonPrimitive.content,
                    vip = obj["vip"]?.jsonPrimitive?.content == "true",
                ),
            )
        }

        val editor = RuleEditor(api = CoreApi(fake), scope = backgroundScope)
        editor.refresh()

        failNext = true
        editor.launchSetMode(groupId = "", contactId = contactId, mode = RuleMode.OFF)
        // Optimistic immediately while RPC is in flight
        assertEquals(RuleMode.OFF, editor.state.value.resolve(contactId = contactId, isGroupChat = false).selectedMode)

        failGate.complete(Unit)
        runCurrent()

        // Rolled back to confirmed GHOST + VIP = true
        val rolledBack = editor.state.value.resolve(contactId = contactId, isGroupChat = false)
        assertEquals(RuleMode.GHOST, rolledBack.selectedMode)
        assertTrue(rolledBack.vip)
        assertTrue(editor.state.value.error!! == CoreErrors.WHATSAPP_ERROR)
    }

    @Test
    fun failedCreationRollsBackToNoRule() = runTest {
        val fake = FakeCoreClient()
        val gate = CompletableDeferred<Unit>()

        fake.onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult())
        }
        fake.onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings(defaultDmMode = RuleMode.ALL))
        }
        fake.onCall("rules.set") {
            gate.await()
            throw RpcException(1003, "write failed")
        }

        val editor = RuleEditor(api = CoreApi(fake), scope = backgroundScope)
        editor.refresh()

        editor.launchSetMode(groupId = "", contactId = contactId, mode = RuleMode.LOG)
        assertTrue(editor.state.value.resolve(contactId = contactId, isGroupChat = false).hasOwnRule)
        assertEquals(RuleMode.LOG, editor.state.value.resolve(contactId = contactId, isGroupChat = false).selectedMode)

        gate.complete(Unit)
        runCurrent()

        val rolledBack = editor.state.value.resolve(contactId = contactId, isGroupChat = false)
        assertFalse(rolledBack.hasOwnRule)
        assertEquals(RuleMode.ALL, rolledBack.selectedMode)
        assertTrue(editor.state.value.error!! == CoreErrors.WHATSAPP_ERROR)
    }

    @Test
    fun clearAfterUnconfirmedCreateDeletesServerRuleWhenIdArrives() = runTest {
        val fake = FakeCoreClient()
        val createGate = CompletableDeferred<Unit>()
        val deletedIds = mutableListOf<String>()

        fake.onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult())
        }
        fake.onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings())
        }
        fake.onCall("rules.set") { params ->
            createGate.await()
            val obj = params as JsonObject
            json.encodeToJsonElement(
                Rule.serializer(),
                Rule(
                    id = "created-99",
                    groupId = obj["groupId"]!!.jsonPrimitive.content,
                    contactId = obj["contactId"]!!.jsonPrimitive.content,
                    mode = obj["mode"]!!.jsonPrimitive.content,
                ),
            )
        }
        fake.onCall("rules.delete") { params ->
            deletedIds += (params as JsonObject)["id"]!!.jsonPrimitive.content
            json.encodeToJsonElement(OkResult.serializer(), OkResult())
        }

        val editor = RuleEditor(api = CoreApi(fake), scope = backgroundScope)
        editor.refresh()

        editor.launchSetMode(groupId = "", contactId = contactId, mode = RuleMode.GHOST)
        assertTrue(editor.state.value.resolve(contactId = contactId, isGroupChat = false).hasOwnRule)
        runCurrent()

        // User resets before create returns an ID
        editor.launchClear(groupId = "", contactId = contactId)
        assertFalse(editor.state.value.resolve(contactId = contactId, isGroupChat = false).hasOwnRule)
        runCurrent()

        // Create returns ID -> orphaned server rule is deleted
        createGate.complete(Unit)
        runCurrent()

        assertEquals(listOf("created-99"), deletedIds)
        assertFalse(editor.state.value.resolve(contactId = contactId, isGroupChat = false).hasOwnRule)
    }

    @Test
    fun sharedRuleEditorFeedsBothMenuAndDetailStateFlows() = runTest {
        val fake = FakeCoreClient()
        val rules = mutableListOf<Rule>()

        fake.onCall("chats.get") {
            json.encodeToJsonElement(ChatSummary.serializer(), ChatSummary(id = contactId, title = "Ali"))
        }
        fake.onCall("stats.contact") {
            json.encodeToJsonElement(ContactStats.serializer(), ContactStats())
        }
        fake.onCall("sessions.list") {
            json.encodeToJsonElement(ListResult.serializer(Session.serializer()), ListResult<Session>())
        }
        fake.onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings(defaultDmMode = RuleMode.ALL))
        }
        fake.onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult(items = rules.toList()))
        }
        fake.onCall("rules.set") { params ->
            val obj = params as JsonObject
            val r = Rule(
                id = "r1",
                groupId = obj["groupId"]!!.jsonPrimitive.content,
                contactId = obj["contactId"]!!.jsonPrimitive.content,
                mode = obj["mode"]!!.jsonPrimitive.content,
                vip = obj["vip"]?.jsonPrimitive?.content == "true",
            )
            rules.clear()
            rules.add(r)
            json.encodeToJsonElement(Rule.serializer(), r)
        }

        val api = CoreApi(fake)
        val shared = RuleEditor(api = api, scope = backgroundScope)
        val detailVm = ContactDetailViewModel(api = api, ruleEditor = shared, scope = backgroundScope)
        val feedVm = FeedViewModel(api = api, ruleEditor = shared, scope = backgroundScope)

        detailVm.load(contactId)
        runCurrent()

        // Change via Feed quick rule
        val session = Session(id = "s1", chatId = contactId, senderId = contactId, state = "abandoned")
        feedVm.toggleVipForSession(session)
        runCurrent()

        assertTrue(detailVm.uiState.value.vip)
        assertEquals(RuleMode.ALL, detailVm.uiState.value.effectiveMode)
        assertTrue(feedVm.rulesState.value.resolve(contactId = contactId, isGroupChat = false).vip)
    }

    @Test
    fun preSelectionLogicFollowsRulesAndSettingsHierarchy() {
        val dmDefaultSettings = Settings(defaultDmMode = RuleMode.ALL, defaultGroupMode = RuleMode.GHOST)
        val customDefaultSettings = Settings(
            defaultDmMode = RuleMode.LOG,
            defaultGroupMode = RuleMode.OFF,
            contactRulesApplyInGroups = false,
        )

        // 1. DM without rule -> defaultDmMode ("Varsayılan kullanılıyor")
        val dmDefault = RuleEditor.resolve(
            rulesByKey = emptyMap(),
            settings = dmDefaultSettings,
            groupId = "",
            contactId = contactId,
            isGroupChat = false,
        )
        assertEquals(RuleMode.ALL, dmDefault.selectedMode)
        assertFalse(dmDefault.hasOwnRule)
        assertEquals(ModeSource.DEFAULT_DM, dmDefault.source)

        val dmCustomDefault = RuleEditor.resolve(
            rulesByKey = emptyMap(),
            settings = customDefaultSettings,
            groupId = "",
            contactId = contactId,
            isGroupChat = false,
        )
        assertEquals(RuleMode.LOG, dmCustomDefault.selectedMode)
        assertEquals(ModeSource.DEFAULT_DM, dmCustomDefault.source)

        // 2. Group without rule -> defaultGroupMode
        val grpDefault = RuleEditor.resolve(
            rulesByKey = emptyMap(),
            settings = dmDefaultSettings,
            groupId = groupId,
            contactId = "",
            isGroupChat = true,
        )
        assertEquals(RuleMode.GHOST, grpDefault.selectedMode)
        assertFalse(grpDefault.hasOwnRule)
        assertEquals(ModeSource.DEFAULT_GROUP, grpDefault.source)

        // 3. Participant in group: participant > group > (contact if enabled) > defaultGroupMode
        val contactRule = Rule(id = "rc", groupId = "", contactId = contactId, mode = RuleMode.ALL, vip = true)
        val groupRule = Rule(id = "rg", groupId = groupId, contactId = "", mode = RuleMode.LOG)
        val participantRule = Rule(id = "rp", groupId = groupId, contactId = contactId, mode = RuleMode.OFF)

        val onlyContactRuleDisabled = RuleEditor.resolve(
            rulesByKey = mapOf(RuleKey("", contactId) to contactRule),
            settings = customDefaultSettings,
            groupId = groupId,
            contactId = contactId,
            isGroupChat = true,
        )
        assertEquals(RuleMode.OFF, onlyContactRuleDisabled.selectedMode)
        assertEquals(ModeSource.DEFAULT_GROUP, onlyContactRuleDisabled.source)

        val contactRuleEnabled = RuleEditor.resolve(
            rulesByKey = mapOf(RuleKey("", contactId) to contactRule),
            settings = customDefaultSettings.copy(contactRulesApplyInGroups = true),
            groupId = groupId,
            contactId = contactId,
            isGroupChat = true,
        )
        assertEquals(RuleMode.ALL, contactRuleEnabled.selectedMode)
        assertEquals(ModeSource.CONTACT_RULE, contactRuleEnabled.source)
        assertFalse(contactRuleEnabled.hasOwnRule)

        val inheritedGroup = RuleEditor.resolve(
            rulesByKey = mapOf(RuleKey(groupId, "") to groupRule, RuleKey("", contactId) to contactRule),
            settings = customDefaultSettings.copy(contactRulesApplyInGroups = true),
            groupId = groupId,
            contactId = contactId,
            isGroupChat = true,
        )
        assertEquals(RuleMode.LOG, inheritedGroup.selectedMode)
        assertEquals(ModeSource.GROUP_RULE, inheritedGroup.source)
        assertFalse(inheritedGroup.hasOwnRule)

        val ownParticipant = RuleEditor.resolve(
            rulesByKey = mapOf(
                RuleKey(groupId, "") to groupRule,
                RuleKey(groupId, contactId) to participantRule,
            ),
            settings = customDefaultSettings,
            groupId = groupId,
            contactId = contactId,
            isGroupChat = true,
        )
        assertEquals(RuleMode.OFF, ownParticipant.selectedMode)
        assertEquals(ModeSource.OWN_RULE, ownParticipant.source)
        assertTrue(ownParticipant.hasOwnRule)
    }

    @Test
    fun mutePreservesPriorRuleWithVipAndUnmuteRestoresAcrossRestarts() = runTest {
        val fake = FakeCoreClient()
        val prefs = mutableMapOf<String, String>()
        val storedRules = linkedMapOf(
            "r1" to Rule(id = "r1", groupId = "", contactId = contactId, mode = RuleMode.GHOST, vip = true),
        )
        fake.onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult(items = storedRules.values.toList()))
        }
        fake.onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings(defaultDmMode = RuleMode.ALL))
        }
        fake.onCall("rules.set") { params ->
            val obj = params as JsonObject
            val rule = Rule(
                id = obj["id"]?.jsonPrimitive?.content ?: "r1",
                groupId = obj["groupId"]!!.jsonPrimitive.content,
                contactId = obj["contactId"]!!.jsonPrimitive.content,
                mode = obj["mode"]!!.jsonPrimitive.content,
                vip = obj["vip"]?.jsonPrimitive?.content == "true",
            )
            storedRules[rule.id!!] = rule
            json.encodeToJsonElement(Rule.serializer(), rule)
        }

        val api = CoreApi(fake)
        val editor1 = RuleEditor(
            api = api,
            scope = backgroundScope,
            getPreference = { prefs[it] },
            setPreference = { k, v -> if (v == null) prefs.remove(k) else prefs[k] = v },
        )
        editor1.refresh()

        editor1.mute(groupId = "", contactId = contactId)
        assertEquals(RuleMode.LOG, editor1.state.value.rulesByKey[RuleKey("", contactId)]?.mode)
        assertEquals(false, editor1.state.value.rulesByKey[RuleKey("", contactId)]?.vip)
        assertTrue(prefs.containsKey(RuleEditor.PREF_MUTED_PREVIOUS))

        // Simulate app restart with a fresh RuleEditor reading persisted preferences
        val editor2 = RuleEditor(
            api = api,
            scope = backgroundScope,
            getPreference = { prefs[it] },
            setPreference = { k, v -> if (v == null) prefs.remove(k) else prefs[k] = v },
        )
        editor2.refresh()
        assertTrue(editor2.unmute(groupId = "", contactId = contactId))

        val restored = editor2.state.value.rulesByKey[RuleKey("", contactId)]
        assertEquals(RuleMode.GHOST, restored?.mode)
        assertEquals(true, restored?.vip)
    }

    @Test
    fun muteWithoutPriorRuleDeletesRuleOnUnmuteEvenAfterRestart() = runTest {
        val fake = FakeCoreClient()
        val prefs = mutableMapOf<String, String>()
        val storedRules = linkedMapOf<String, Rule>()
        var deleteCount = 0
        fake.onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult(items = storedRules.values.toList()))
        }
        fake.onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings(defaultDmMode = RuleMode.ALL))
        }
        fake.onCall("rules.set") { params ->
            val obj = params as JsonObject
            val rule = Rule(
                id = "r_temp",
                groupId = obj["groupId"]!!.jsonPrimitive.content,
                contactId = obj["contactId"]!!.jsonPrimitive.content,
                mode = obj["mode"]!!.jsonPrimitive.content,
                vip = obj["vip"]?.jsonPrimitive?.content == "true",
            )
            storedRules[rule.id!!] = rule
            json.encodeToJsonElement(Rule.serializer(), rule)
        }
        fake.onCall("rules.delete") { params ->
            deleteCount++
            val id = (params as JsonObject)["id"]!!.jsonPrimitive.content
            storedRules.remove(id)
            json.encodeToJsonElement(OkResult.serializer(), OkResult(ok = true))
        }

        val api = CoreApi(fake)
        val editor1 = RuleEditor(
            api = api,
            scope = backgroundScope,
            getPreference = { prefs[it] },
            setPreference = { k, v -> if (v == null) prefs.remove(k) else prefs[k] = v },
        )
        editor1.refresh()
        editor1.mute(groupId = "", contactId = contactId)
        assertEquals(RuleMode.LOG, editor1.state.value.rulesByKey[RuleKey("", contactId)]?.mode)

        // Fresh RuleEditor after restart must still know prior rule was null -> delete on unmute
        val editor2 = RuleEditor(
            api = api,
            scope = backgroundScope,
            getPreference = { prefs[it] },
            setPreference = { k, v -> if (v == null) prefs.remove(k) else prefs[k] = v },
        )
        editor2.refresh()
        assertTrue(editor2.unmute(groupId = "", contactId = contactId))
        assertEquals(1, deleteCount)
        assertFalse(editor2.state.value.rulesByKey.containsKey(RuleKey("", contactId)))
        assertFalse(editor2.state.value.resolve(contactId = contactId, isGroupChat = false).hasOwnRule)
    }

    @Test
    fun vipOffDeletesOrphanRuleWhenModeMatchesDefaultAndKeepsCustomModeRule() = runTest {
        val fake = FakeCoreClient()
        val storedRules = linkedMapOf<String, Rule>()
        var deleteCalls = 0
        fake.onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult(items = storedRules.values.toList()))
        }
        fake.onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings(defaultDmMode = RuleMode.GHOST))
        }
        fake.onCall("rules.set") { params ->
            val obj = params as JsonObject
            val rule = Rule(
                id = obj["id"]?.jsonPrimitive?.content ?: "r_vip",
                groupId = obj["groupId"]!!.jsonPrimitive.content,
                contactId = obj["contactId"]!!.jsonPrimitive.content,
                mode = obj["mode"]!!.jsonPrimitive.content,
                vip = obj["vip"]?.jsonPrimitive?.content == "true",
            )
            storedRules[rule.id!!] = rule
            json.encodeToJsonElement(Rule.serializer(), rule)
        }
        fake.onCall("rules.delete") { params ->
            deleteCalls++
            storedRules.remove((params as JsonObject)["id"]!!.jsonPrimitive.content)
            json.encodeToJsonElement(OkResult.serializer(), OkResult(ok = true))
        }

        val editor = RuleEditor(api = CoreApi(fake), scope = backgroundScope)
        editor.refresh()

        // Enabling VIP creates rule with fallback default mode (GHOST)
        editor.setVip(groupId = "", contactId = contactId, vip = true, isGroupChat = false)
        val created = editor.state.value.rulesByKey[RuleKey("", contactId)]
        assertEquals(RuleMode.GHOST, created?.mode)
        assertEquals(true, created?.vip)

        // Disabling VIP when mode == defaultDmMode deletes the rule cleanly
        editor.setVip(groupId = "", contactId = contactId, vip = false, isGroupChat = false)
        assertEquals(1, deleteCalls)
        assertNull(editor.state.value.rulesByKey[RuleKey("", contactId)])
        assertFalse(editor.state.value.resolve(contactId = contactId, isGroupChat = false).hasOwnRule)

        // Disabling VIP when rule has a non-default custom mode keeps the rule with vip = false
        editor.setMode(groupId = "", contactId = contactId, mode = RuleMode.ALL)
        editor.setVip(groupId = "", contactId = contactId, vip = true, isGroupChat = false)
        editor.setVip(groupId = "", contactId = contactId, vip = false, isGroupChat = false)
        assertEquals(1, deleteCalls)
        val kept = editor.state.value.rulesByKey[RuleKey("", contactId)]
        assertEquals(RuleMode.ALL, kept?.mode)
        assertEquals(false, kept?.vip)
    }
}
