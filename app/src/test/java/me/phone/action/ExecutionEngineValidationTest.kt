package me.phone.action

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import me.phone.action.core.execution.ExecutionEngine
import me.phone.action.core.permissions.AppPermission
import me.phone.action.core.permissions.PermissionManager
import me.phone.action.data.model.ActionRequest
import me.phone.action.data.model.ActionStatus
import me.phone.action.data.model.ActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ExecutionEngineValidationTest {
    private lateinit var context: Context
    private lateinit var permissionManager: PermissionManager
    private lateinit var engine: ExecutionEngine

    @Before
    fun setUp() {
        context = mockk(relaxed = true)
        permissionManager = mockk(relaxed = true)
        every { permissionManager.check(AppPermission.WRITE_SETTINGS) } returns false
        every { permissionManager.check(AppPermission.ACCESSIBILITY) } returns false
        engine = ExecutionEngine(context, permissionManager)
    }

    private fun req(type: ActionType, params: Map<String, String> = emptyMap()) =
        ActionRequest(actionId = "test-1", type = type, parameters = params)

    @Test
    fun `url validation only permits http and https schemes`() {
        assertFalse(engine.validate(req(ActionType.OPEN_URL, mapOf("url" to "javascript:alert(1)"))).isValid)
        assertFalse(engine.validate(req(ActionType.OPEN_URL, mapOf("url" to "file:///etc/passwd"))).isValid)
        assertFalse(engine.validate(req(ActionType.OPEN_URL, mapOf("url" to "intent://x"))).isValid)
        assertTrue(engine.validate(req(ActionType.OPEN_URL, mapOf("url" to "https://example.com"))).isValid)
        assertTrue(engine.validate(req(ActionType.OPEN_URL, mapOf("url" to "http://example.com"))).isValid)
    }

    @Test
    fun `required parameter checks reject blank fields`() {
        assertFalse(engine.validate(req(ActionType.OPEN_APP)).isValid)
        assertTrue(engine.validate(req(ActionType.OPEN_APP, mapOf("query" to "maps"))).isValid)

        assertFalse(engine.validate(req(ActionType.WEB_SEARCH, mapOf("query" to "  "))).isValid)
        assertTrue(engine.validate(req(ActionType.WEB_SEARCH, mapOf("query" to "weather"))).isValid)

        assertFalse(engine.validate(req(ActionType.OPEN_SETTINGS)).isValid)
        assertFalse(engine.validate(req(ActionType.PREPARE_MESSAGE, mapOf("message" to ""))).isValid)
        assertFalse(engine.validate(req(ActionType.RUN_ROUTINE)).isValid)
    }

    @Test
    fun `permission prerequisites surface in validationMessage`() {
        val brightnessDenied = engine.validate(req(ActionType.BRIGHTNESS_UP))
        assertTrue(brightnessDenied.isValid)
        assertNotNull(brightnessDenied.validationMessage)

        every { permissionManager.check(AppPermission.WRITE_SETTINGS) } returns true
        assertNull(engine.validate(req(ActionType.BRIGHTNESS_UP)).validationMessage)

        val backDenied = engine.validate(req(ActionType.GO_BACK))
        assertNotNull(backDenied.validationMessage)
        every { permissionManager.check(AppPermission.ACCESSIBILITY) } returns true
        assertNull(engine.validate(req(ActionType.GO_BACK)).validationMessage)
    }

    @Test
    fun `cancelAll causes subsequent execute to return CANCELLED`() = runBlocking {
        engine.cancelAll()
        val result = engine.execute(req(ActionType.VOLUME_UP))
        assertEquals(ActionStatus.CANCELLED, result.status)
        engine.resetCancellation()
    }

    @Test
    fun `missing permission blocks execution with FAILED status`() = runBlocking {
        engine.resetCancellation()
        every { permissionManager.check(AppPermission.WRITE_SETTINGS) } returns false
        val result = engine.execute(req(ActionType.BRIGHTNESS_UP))
        assertEquals(ActionStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
    }
}
