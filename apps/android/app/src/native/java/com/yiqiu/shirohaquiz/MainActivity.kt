package com.yiqiu.shirohaquiz

import android.os.Bundle
import android.content.ComponentCallbacks2
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.yiqiu.shirohaquiz.document.DocumentRecognitionManager
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.app.ShirohaAppShell
import com.yiqiu.shirohaquiz.ui.components.clearMathRenderCaches
import com.yiqiu.shirohaquiz.ui.theme.ShirohaMotion
import com.yiqiu.shirohaquiz.ui.theme.ShirohaQuizTheme
import com.yiqiu.shirohaquiz.util.LauncherIconSwitcher
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        QuizRepository.init(applicationContext)
        DocumentRecognitionManager.init(applicationContext)
        com.yiqiu.shirohaquiz.sync.webdav.WebDavAutoBackup.schedule(applicationContext)
        // 冷启动差分对账：本地 Room 数据先渲染，网络在后台跑，3 秒超时即放弃。
        com.yiqiu.shirohaquiz.sync.webdav.sync.WebDavColdStartSync.trigger(applicationContext)
        // 公式引擎预热：把 KaTeX 页面与字体提前加载进复用池，首屏含公式的题目即可直接注入。
        runCatching { com.yiqiu.shirohaquiz.ui.text.MathWebViewPool.prewarm(applicationContext) }
        // DOM 渲染缓存预热：把最近落库的排版结果灌进内存 LRU，命中后跳过 KaTeX 解析。
        // Room 是同步读，必须离开主线程；预热完成前 MathRichText 会走正常渲染路径，不影响首屏。
        runCatching {
            java.util.concurrent.Executors.newSingleThreadExecutor { r ->
                Thread(r, "shiroha-domcache-warm").apply { isDaemon = true }
            }.execute {
                runCatching {
                    com.yiqiu.shirohaquiz.core.text.MathDomCache.warm(applicationContext)
                }
            }
        }
        // 插件体系：桥 + 插件来源（工作区 plugins/ 优先，回退 assets/plugins）
        runCatching {
            com.yiqiu.shirohaquiz.ui.text.MathPluginHost.bridge =
                com.yiqiu.shirohaquiz.plugins.QuizPluginBridge(applicationContext)
            com.yiqiu.shirohaquiz.ui.text.MathPluginHost.loader = {
                com.yiqiu.shirohaquiz.plugins.PluginRepository.loadBundle(applicationContext)
            }
        }
        // 工作区 Inbox：冷启动后台扫描（IO 解析 → 主线程落库），没有工作区时零开销。
        com.yiqiu.shirohaquiz.inbox.InboxImporter.trigger(applicationContext)
        // 本地控制接口：按设置开关决定是否监听 8080。
        com.yiqiu.shirohaquiz.api.LocalApiController.syncWithSettings(applicationContext)
        LauncherIconSwitcher.applyShirohaMode(applicationContext, QuizRepository.shirohaModeEnabled)
        applyStatusBarTheme(QuizRepository.darkThemeEnabled)
        setContent {
            val darkTheme = QuizRepository.darkThemeEnabled
            SideEffect {
                applyStatusBarTheme(darkTheme)
            }
            ShirohaQuizTheme(darkTheme = darkTheme) {
                ShirohaStartupGate {
                    ShirohaAppShell()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        clearMathRenderCaches()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) clearMathRenderCaches()
    }

    private fun applyStatusBarTheme(darkTheme: Boolean) {
        window.statusBarColor = if (darkTheme) {
            Color(0xFF0E1627).toArgb()
        } else {
            Color(0xFFF7F9FF).toArgb()
        }
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !darkTheme
    }
}

@Composable
private fun ShirohaStartupGate(
    content: @Composable () -> Unit
) {
    var showSplash by remember {
        mutableStateOf(QuizRepository.shirohaModeEnabled && QuizRepository.startupSplashEnabled)
    }

    LaunchedEffect(Unit) {
        if (showSplash) {
            delay(ShirohaMotion.SplashHoldMillis.toLong())
            showSplash = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        content()
        AnimatedVisibility(
            visible = showSplash,
            exit = fadeOut(animationSpec = tween(durationMillis = ShirohaMotion.SplashFadeMillis))
        ) {
            ShirohaSplashArtwork()
        }
    }
}

@Composable
private fun ShirohaSplashArtwork() {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(horizontal = 12.dp, vertical = 16.dp)
    ) {
        val compact = maxHeight < 520.dp
        val titleSize = if (maxWidth < 320.dp || compact) 32.sp else 38.sp
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(R.drawable.splash_butterfly),
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(0.84f),
                    contentScale = ContentScale.Fit
                )
            }
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color(0xFF3D6096))) { append("Shiroha") }
                    withStyle(SpanStyle(color = Color(0xFFDF8CA9))) { append("Quiz") }
                },
                fontSize = titleSize,
                letterSpacing = (-1.8).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.padding(top = if (compact) 8.dp else 16.dp,
                    bottom = if (compact) 4.dp else 36.dp)
            )
        }
    }
}
