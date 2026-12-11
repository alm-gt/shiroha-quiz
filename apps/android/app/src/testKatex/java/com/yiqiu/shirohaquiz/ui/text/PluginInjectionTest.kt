package com.yiqiu.shirohaquiz.ui.text

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 插件注入脚本必须「一个插件炸了不影响别人」，且文本内容不能越出字符串字面量。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PluginInjectionTest {

    private fun bundle(css: List<Pair<String, String>> = emptyList(), js: List<Pair<String, String>> = emptyList()) =
        PluginBundle(
            css = css.map { PluginAsset(it.first, it.second) },
            js = js.map { PluginAsset(it.first, it.second) }
        )

    @Test
    fun `empty bundle injects nothing`() {
        assertNull(PluginInjection.buildScript(PluginBundle.EMPTY))
    }

    @Test
    fun `each js file is wrapped in its own try catch`() {
        val script = requireNotNull(
            PluginInjection.buildScript(bundle(js = listOf("a.js" to "throw new Error('a')", "b.js" to "window.b=1")))
        )
        assertTrue(script.contains("try{(function(){/* a.js */"))
        assertTrue(script.contains("try{(function(){/* b.js */"))
        // 两个独立 try 块，a 抛错时 b 仍然执行
        assertTrue(script.split("catch(e){}").size >= 4)
    }

    @Test
    fun `css is injected through a style element with escaped content`() {
        val css = ".katex { color: \"red\"; }</style><script>"
        val script = requireNotNull(PluginInjection.buildScript(bundle(css = listOf("x.css" to css))))
        assertTrue(script.contains("document.createElement('style')"))
        assertTrue("必须 JSON 转义，不能把 </style> 原样写进脚本", !script.contains("</style>"))
        assertTrue(script.contains("\\\""))
    }

    @Test
    fun `bootstrap defines the plugin hook`() {
        assertTrue(PluginInjection.BOOTSTRAP.contains("window.ShirohaPlugin"))
        assertTrue(PluginInjection.BOOTSTRAP.contains("onAnswer"))
        assertTrue(PluginInjection.BOOTSTRAP.contains("emitAnswer"))
    }
}