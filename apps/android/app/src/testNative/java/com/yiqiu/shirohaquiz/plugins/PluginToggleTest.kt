package com.yiqiu.shirohaquiz.plugins

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 8：插件开关必须真的影响注入，而不只是 UI 上变灰。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PluginToggleTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        context.getSharedPreferences("shiroha_plugins", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        context.getSharedPreferences("shiroha_plugins", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun pluginsAreEnabledByDefault() {
        val entries = PluginRepository.listPlugins(context)
        assertTrue("内置插件应被扫描到", entries.any { it.name == "time-tracker.js" })
        assertTrue("默认启用", entries.all { it.enabled })
        val bundle = PluginRepository.loadBundle(context)
        assertTrue(bundle.js.any { it.name == "combo-effect.js" })
        assertTrue(bundle.css.any { it.name == "combo-effect.css" })
    }

    @Test
    fun disablingJsExcludesItsCodeFromBundle() {
        PluginSettings.setEnabled(context, "combo-effect.js", false)

        val bundle = PluginRepository.loadBundle(context)
        assertFalse(
            "被关闭的脚本不应出现在注入列表",
            bundle.js.any { it.name == "combo-effect.js" }
        )
        val allCode = bundle.js.joinToString("\n") { it.content }
        assertFalse("被关闭的脚本代码不应混进注入内容", allCode.contains("combo-layer"))
        assertTrue("其它脚本不受影响", bundle.js.any { it.name == "time-tracker.js" })

        val entry = PluginRepository.listPlugins(context).first { it.name == "combo-effect.js" }
        assertFalse("列表里仍要显示，只是标记为关闭", entry.enabled)
    }

    @Test
    fun disablingCssUpdatesEnabledCounts() {
        assertEquals(1 to 2, PluginRepository.enabledCounts(context))

        PluginSettings.setEnabled(context, "combo-effect.css", false)

        assertEquals(0 to 2, PluginRepository.enabledCounts(context))
        val bundle = PluginRepository.loadBundle(context)
        assertFalse(bundle.css.any { it.name == "combo-effect.css" })
    }
}