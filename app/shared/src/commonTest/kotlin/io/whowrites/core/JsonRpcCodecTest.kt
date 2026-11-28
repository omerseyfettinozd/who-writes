package io.whowrites.core

import io.whowrites.model.ChatSummary
import io.whowrites.model.ConnState
import io.whowrites.model.Me
import io.whowrites.model.Rule
import io.whowrites.model.RuleMode
import io.whowrites.model.Session
import io.whowrites.model.SessionState
import io.whowrites.model.Status
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsonRpcCodecTest {

    private val codec = JsonRpcCodec()

    @Test
    fun encodeRequestWithAndWithoutParams() {
        val noParams = codec.encodeRequest(id = 1L, method = "status.get")
        val objNoParams = codec.json.parseToJsonElement(noParams).jsonObject
        assertEquals("2.0", objNoParams["jsonrpc"]?.jsonPrimitive?.content)
        assertEquals(1L, objNoParams["id"]?.jsonPrimitive?.long)
        assertEquals("status.get", objNoParams["method"]?.jsonPrimitive?.content)
        assertNull(objNoParams["params"])

        val withParams = codec.encodeRequest(
            id = 42L,
            method = "pair.start",
            params = buildJsonObject {
                put("method", "code")
                put("phone", "905551112233")
            },
        )
        val objWithParams = codec.json.parseToJsonElement(withParams).jsonObject
        assertEquals(42L, objWithParams["id"]?.jsonPrimitive?.long)
        assertEquals("pair.start", objWithParams["method"]?.jsonPrimitive?.content)
        assertEquals("code", objWithParams["params"]?.jsonObject?.get("method")?.jsonPrimitive?.content)
        assertEquals("905551112233", objWithParams["params"]?.jsonObject?.get("phone")?.jsonPrimitive?.content)
    }

    @Test
    fun decodeSuccessResponseAndDeserializeResult() {
        val raw = """
            {
              "jsonrpc": "2.0",
              "id": 7,
              "result": {
                "conn": "connected",
                "me": {"jid": "905551112233@s.whatsapp.net", "name": "Omer", "phone": "905551112233"},
                "since": 1700000000000,
                "online": true,
                "version": "2.0.0",
                "platform": "linux"
              }
            }
        """.trimIndent()

        val incoming = codec.decodeIncoming(raw)
        val response = assertIs<RpcIncoming.Response>(incoming)
        assertEquals(7L, response.id)

        val status = codec.decodeResult(response.result, Status.serializer())
        assertEquals(ConnState.CONNECTED, status.conn)
        assertEquals("Omer", status.me?.name)
        assertTrue(status.online)
        assertEquals("linux", status.platform)
    }

    @Test
    fun decodeErrorResponse() {
        val raw = """
            {"jsonrpc":"2.0","id":3,"error":{"code":1001,"message":"not paired"}}
        """.trimIndent()

        val incoming = codec.decodeIncoming(raw)
        val err = assertIs<RpcIncoming.ErrorResponse>(incoming)
        assertEquals(3L, err.id)
        assertEquals(1001, err.code)
        assertEquals("not paired", err.message)
    }

    @Test
    fun decodeInvalidJsonThrowsParseError() {
        val ex = assertFailsWith<RpcException> {
            codec.decodeIncoming("{not valid json")
        }
        assertEquals(JsonRpcCodec.PARSE_ERROR, ex.code)
    }

    @Test
    fun decodeNotificationsAndCoreEvents() {
        val qrIncoming = assertIs<RpcIncoming.Notification>(
            codec.decodeIncoming("""{"jsonrpc":"2.0","method":"pair.qr","params":{"code":"QR-DATA-123"}}"""),
        )
        val qrEvent = assertIs<CoreEvent.PairQr>(codec.decodeEvent(qrIncoming.method, qrIncoming.params))
        assertEquals("QR-DATA-123", qrEvent.code)

        val codeIncoming = assertIs<RpcIncoming.Notification>(
            codec.decodeIncoming("""{"jsonrpc":"2.0","method":"pair.code","params":{"code":"ABCD-EFGH"}}"""),
        )
        val codeEvent = assertIs<CoreEvent.PairCode>(codec.decodeEvent(codeIncoming.method, codeIncoming.params))
        assertEquals("ABCD-EFGH", codeEvent.code)

        val successIncoming = assertIs<RpcIncoming.Notification>(
            codec.decodeIncoming("""{"jsonrpc":"2.0","method":"pair.success","params":{"me":{"jid":"1@s.whatsapp.net","name":"Ali","phone":"90500"}}}"""),
        )
        val successEvent = assertIs<CoreEvent.PairSuccess>(codec.decodeEvent(successIncoming.method, successIncoming.params))
        assertEquals(Me(jid = "1@s.whatsapp.net", name = "Ali", phone = "90500"), successEvent.me)

        val sessionIncoming = assertIs<RpcIncoming.Notification>(
            codec.decodeIncoming(
                """{"jsonrpc":"2.0","method":"session.upsert","params":{"id":"01J","chatId":"c1","senderId":"s1","isGroup":false,"chatName":"Mehmet","senderName":"Mehmet","media":"","state":"abandoned","reason":"paused","startedAt":1000,"lastSignalAt":15000,"signals":3,"typedMs":14000,"notified":true}}""",
            ),
        )
        val sessionEvent = assertIs<CoreEvent.SessionUpsert>(codec.decodeEvent(sessionIncoming.method, sessionIncoming.params))
        assertEquals("01J", sessionEvent.session.id)
        assertEquals(SessionState.ABANDONED, sessionEvent.session.state)
        assertEquals(14_000L, sessionEvent.session.typedMs)

        val contactsIncoming = assertIs<RpcIncoming.Notification>(
            codec.decodeIncoming("""{"jsonrpc":"2.0","method":"contacts.changed","params":{}}"""),
        )
        assertIs<CoreEvent.ContactsChanged>(codec.decodeEvent(contactsIncoming.method, contactsIncoming.params))

        val statusIncoming = assertIs<RpcIncoming.Notification>(
            codec.decodeIncoming("""{"jsonrpc":"2.0","method":"status.changed","params":{"conn":"disconnected","since":10,"online":false,"version":"2.0.0","platform":"android"}}"""),
        )
        val statusEvent = assertIs<CoreEvent.StatusChanged>(codec.decodeEvent(statusIncoming.method, statusIncoming.params))
        assertEquals(ConnState.DISCONNECTED, statusEvent.status.conn)

        assertNull(codec.decodeEvent("unknown.event", buildJsonObject {}))
    }

    @Test
    fun registryMatchesOutOfOrderResponsesAndErrors() = runTest {
        val registry = RpcCallRegistry(startId = 10L)
        val (id1, def1) = registry.register()
        val (id2, def2) = registry.register()
        val (id3, def3) = registry.register()

        assertEquals(10L, id1)
        assertEquals(11L, id2)
        assertEquals(12L, id3)

        val job1 = async { def1.await() }
        val job2 = async { def2.await() }

        assertTrue(registry.complete(id2, JsonPrimitive("second")))
        assertTrue(registry.complete(id1, JsonPrimitive("first")))
        assertTrue(registry.completeError(id3, RpcException(-32601, "method not found")))

        assertEquals(JsonPrimitive("first"), job1.await())
        assertEquals(JsonPrimitive("second"), job2.await())

        val ex = assertFailsWith<RpcException> { def3.await() }
        assertEquals(-32601, ex.code)
    }

    @Test
    fun registryFailAllCancelsAllPendingCalls() = runTest {
        val registry = RpcCallRegistry()
        val (_, def1) = registry.register()
        val (_, def2) = registry.register()

        registry.failAll(IllegalStateException("socket closed"))

        assertFailsWith<IllegalStateException> { def1.await() }
        assertFailsWith<IllegalStateException> { def2.await() }
    }

    @Test
    fun coreApiBuildsExpectedRpcMethodsAndParams() = runTest {
        val recorded = mutableListOf<Pair<String, JsonElement?>>()
        val fakeClient = object : CoreClient {
            override val events: SharedFlow<CoreEvent> = MutableSharedFlow()
            override val connection: StateFlow<ClientConnection> = MutableStateFlow(ClientConnection.Connected)

            override suspend fun <T> call(
                method: String,
                params: JsonElement?,
                deserializer: DeserializationStrategy<T>,
            ): T {
                recorded += method to params
                val responseJson = when (method) {
                    "status.get" -> """{"conn":"connected","since":1,"online":true,"version":"2.0.0","platform":"linux"}"""
                    "sessions.list" -> """{"items":[],"nextBefore":null}"""
                    "sessions.delete" -> """{"deleted":2}"""
                    "rules.set" -> """{"id":"r1","groupId":"","contactId":"c1","mode":"ghost","vip":true}"""
                    "settings.set" -> """{"defaultDmMode":"all","defaultGroupMode":"ghost","contactRulesApplyInGroups":false,"quietHours":{"enabled":false,"start":"00:00","end":"08:00","days":[1,2,3,4,5,6,7]},"pausedUntil":0,"rateLimitPer10Min":6,"notifyAudio":true,"timing":{"expireAfterMs":25000,"sendGraceMs":6000,"minGhostTypingMs":1500,"lateMessageWindowMs":20000},"retentionDays":180,"sound":true,"autostart":true,"language":"tr"}"""
                    "data.export" -> """{"path":"/tmp/export.json"}"""
                    "chats.get" -> """{"id":"c1","title":"~ Ali","subtitle":"+90 555","phone":"90555","isSaved":false}"""
                    else -> """{"ok":true}"""
                }
                return codec.json.decodeFromString(deserializer, responseJson)
            }

            override fun close() = Unit
        }

        val api = CoreApi(fakeClient)
        api.statusGet()
        api.pairStartCode("905551112233")
        api.sessionsList(filter = "ghost", query = "mehmet", limit = 25)
        api.sessionsDelete(ids = listOf("a", "b"))
        api.rulesSet(Rule(contactId = "c1", mode = RuleMode.GHOST, vip = true))
        api.settingsSet(buildJsonObject { put("sound", false) })
        api.notifyTest("ghost")
        val export = api.dataExport("json")
        val chat = api.chatsGet("c1")

        assertEquals("/tmp/export.json", export.path)
        assertEquals("~ Ali", chat.title)
        assertEquals(
            listOf(
                "status.get",
                "pair.start",
                "sessions.list",
                "sessions.delete",
                "rules.set",
                "settings.set",
                "notify.test",
                "data.export",
                "chats.get",
            ),
            recorded.map { it.first },
        )
        val sessionsParams = assertIs<JsonObject>(recorded[2].second)
        assertEquals("ghost", sessionsParams["filter"]?.jsonPrimitive?.content)
        assertEquals("mehmet", sessionsParams["query"]?.jsonPrimitive?.content)
        assertEquals(25L, sessionsParams["limit"]?.jsonPrimitive?.long)
    }
}
