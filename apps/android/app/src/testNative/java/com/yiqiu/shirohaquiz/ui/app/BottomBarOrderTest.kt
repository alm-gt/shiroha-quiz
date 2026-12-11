package com.yiqiu.shirohaquiz.ui.app

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Round 6 回归：底栏顺序必须是 [首页] → [题库] → [我的]。
 *
 * 顺序由 `MainTab` 的声明顺序决定（底栏与侧栏都只按 `showInBottomBar` 过滤后遍历），
 * 所以这条断言同时保护了图标、文案与点击分支三者不会错位。
 */
class BottomBarOrderTest {

    @Test
    fun `bottom bar shows home bank list me in order`() {
        assertEquals(listOf("首页", "题库", "我的"), bottomBarTabTitles())
    }

    @Test
    fun `bottom bar has exactly three tabs`() {
        assertEquals(3, bottomBarTabTitles().size)
    }
}
