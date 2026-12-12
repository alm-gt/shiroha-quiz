package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.store.ShirohaDatabase
import com.yiqiu.shirohaquiz.security.TestKeystoreRule
import com.yiqiu.shirohaquiz.state.QuizRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.ServerSocket

/**
 * Round 10：启动失败必须被 UI 看见。
 *
 * 以前开关先落盘再启动，端口被占用时开关仍显示"运行中"，用户以为服务活着。
 * 这里真占一个端口，断言：start 返回 false、lastError 有原因、isRunning 为 false，
 * 并且 [LocalApiController.toggle] 会把 enabled 回滚成 false（开关自动弹回）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalApiStartFailureTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val port = 18097

    private lateinit var blocker: ServerSocket

    @Before
    fun setUp() {
        QuizRepository.resetForTesting()
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.awaitIdle()
        QuizRepository.init(context)
        LocalApiController.stop()
        LocalApiSettings.setEnabled(context, false)
        LocalApiSettings.setLocalOnly(context, false)
        blocker = ServerSocket(port)
    }

    @After
    fun tearDown() {
        runCatching { blocker.close() }
        LocalApiController.stop()
        LocalApiSettings.setEnabled(context, false)
        QuizRepository.resetForTesting()
    }

    @Test
    fun startOnOccupiedPortFailsWithoutLeavingHalfStartedServer() {
        val ok = LocalApiController.startOn(context, port)
        assertFalse("端口被占用时必须返回 false", ok)
        assertFalse(LocalApiController.isRunning())
        val error = LocalApiController.lastError
        assertNotNull("必须留下失败原因给 UI", error)
        assertTrue("原因里应带上端口或占用信息，实际：$error", error!!.contains(port.toString()) || error.contains("占用"))
    }

    @Test
    fun toggleRollsBackEnabledFlagOnFailure() {
        val result = LocalApiController.toggleOn(context, true, port)
        assertFalse("开关必须回弹到关闭", result.enabled)
        assertFalse(result.running)
        assertNotNull(result.error)
        assertFalse("偏好必须同步回滚", LocalApiSettings.enabled(context))
    }

    @Test
    fun toggleOffAlwaysClearsState() {
        val result = LocalApiController.toggleOn(context, false, port)
        assertFalse(result.enabled)
        assertFalse(result.running)
        assertFalse(LocalApiSettings.enabled(context))
    }

    @Test
    fun successfulStartReportsRunningAndRemembersEnabled() {
        blocker.close()
        val result = LocalApiController.toggleOn(context, true, port)
        assertTrue("端口空出来后必须真正跑起来：${result.error}", result.enabled)
        assertTrue(result.running)
        assertTrue(LocalApiController.isRunning())
        assertTrue(LocalApiSettings.enabled(context))
        assertEquals(null, LocalApiController.lastError)
    }
}
