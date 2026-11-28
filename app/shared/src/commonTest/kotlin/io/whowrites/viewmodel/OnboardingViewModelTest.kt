package io.whowrites.viewmodel

import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.core.JsonRpcCodec
import io.whowrites.core.RpcException
import io.whowrites.model.Me
import io.whowrites.model.OkResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val json = JsonRpcCodec.DefaultJson

    @Test
    fun qrFlowTracksQrRefreshAndTransitionsOnPairSuccess() = runTest {
        val fake = FakeCoreClient()
        var startedMethod: String? = null
        fake.onCall("pair.start") { params ->
            startedMethod = (params as? JsonObject)?.get("method")?.jsonPrimitive?.content
            json.encodeToJsonElement(OkResult.serializer(), OkResult(ok = true))
        }
        fake.onCall("pair.cancel") {
            json.encodeToJsonElement(OkResult.serializer(), OkResult(ok = true))
        }

        val vm = OnboardingViewModel(api = CoreApi(fake), scope = backgroundScope)
        assertEquals(OnboardingStep.WELCOME, vm.uiState.value.step)

        vm.proceedFromWelcome()
        assertEquals(OnboardingStep.METHOD, vm.uiState.value.step)

        vm.startQrPairing()
        runCurrent()
        assertEquals(OnboardingStep.QR, vm.uiState.value.step)
        assertEquals("qr", startedMethod)
        assertTrue(vm.uiState.value.isLoading)

        fake.emit(CoreEvent.PairQr("2@first-qr-payload"))
        runCurrent()
        assertEquals("2@first-qr-payload", vm.uiState.value.qrCode)
        assertEquals(1, vm.uiState.value.qrGeneration)
        assertFalse(vm.uiState.value.isLoading)

        fake.emit(CoreEvent.PairQr("2@second-qr-payload"))
        runCurrent()
        assertEquals("2@second-qr-payload", vm.uiState.value.qrCode)
        assertEquals(2, vm.uiState.value.qrGeneration)

        val me = Me(jid = "905551234567@s.whatsapp.net", name = "Ömer", phone = "905551234567")
        fake.emit(CoreEvent.PairSuccess(me))
        runCurrent()

        assertEquals(OnboardingStep.SUCCESS_PRIVACY, vm.uiState.value.step)
        assertEquals(me, vm.uiState.value.pairedMe)

        vm.proceedToPermissions()
        assertEquals(OnboardingStep.SUCCESS_PERMISSIONS, vm.uiState.value.step)
    }

    @Test
    fun codeFlowValidatesPhoneEmitsCodeAndHandlesCancel() = runTest {
        val fake = FakeCoreClient()
        var receivedPhone: String? = null
        var cancelCalled = false

        fake.onCall("pair.start") { params ->
            receivedPhone = (params as? JsonObject)?.get("phone")?.jsonPrimitive?.content
            json.encodeToJsonElement(OkResult.serializer(), OkResult(ok = true))
        }
        fake.onCall("pair.cancel") {
            cancelCalled = true
            json.encodeToJsonElement(OkResult.serializer(), OkResult(ok = true))
        }

        val vm = OnboardingViewModel(api = CoreApi(fake), scope = backgroundScope)
        vm.proceedFromWelcome()
        vm.selectCodeMethod()

        // Invalid short number rejected without RPC call
        vm.updatePhoneInput("9055")
        vm.requestPairCode()
        runCurrent()
        assertTrue(vm.uiState.value.phoneInvalid)
        assertNull(receivedPhone)

        // Valid formatted number strips non-digits and requests code
        vm.updatePhoneInput("+90 555 123 4567")
        vm.requestPairCode()
        runCurrent()
        assertFalse(vm.uiState.value.phoneInvalid)
        assertEquals("905551234567", receivedPhone)

        fake.emit(CoreEvent.PairCode("ABCD-EFGH"))
        runCurrent()
        assertEquals("ABCD-EFGH", vm.uiState.value.pairCode)
        assertFalse(vm.uiState.value.isLoading)

        // Going back cancels pairing
        vm.backToMethod()
        runCurrent()
        assertEquals(OnboardingStep.METHOD, vm.uiState.value.step)
        assertNull(vm.uiState.value.pairCode)
        assertTrue(cancelCalled)
    }

    @Test
    fun rpcErrorIsCapturedInUiState() = runTest {
        val fake = FakeCoreClient()
        fake.onCall("pair.start") {
            throw RpcException(1003, "WhatsApp rate limit")
        }

        val vm = OnboardingViewModel(api = CoreApi(fake), scope = backgroundScope)
        vm.proceedFromWelcome()
        vm.startQrPairing()
        runCurrent()

        assertFalse(vm.uiState.value.isLoading)
        assertNotNull(vm.uiState.value.error)
        assertTrue(vm.uiState.value.error!!.contains("WhatsApp rate limit"))
    }
}
