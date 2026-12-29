package com.cloudpulse.music.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 窗口宽度分级（遵循 Material 3 / Android 大屏断点标准）：
 * - COMPACT: < 600dp（手机竖屏、折叠屏外屏、窄分屏）
 * - MEDIUM: 600dp..839dp（折叠屏内屏、竖屏平板、较大分屏）
 * - EXPANDED: >= 840dp（横屏平板、桌面自由窗口）
 */
enum class WindowWidthClass { COMPACT, MEDIUM, EXPANDED }

/**
 * 窗口高度分级（用于识别手机横屏等矮屏场景，避免垂直截断）：
 * - COMPACT: < 480dp
 * - MEDIUM: 480dp..899dp
 * - EXPANDED: >= 900dp
 */
enum class WindowHeightClass { COMPACT, MEDIUM, EXPANDED }

@Immutable
data class AdaptiveLayoutInfo(
    val windowWidth: Dp,
    val windowHeight: Dp,
    val widthClass: WindowWidthClass,
    val heightClass: WindowHeightClass,
    val useNavigationRail: Boolean,
    val useExpandedRail: Boolean,
    val railWidth: Dp,
    val contentWidth: Dp
) {
    val isCompactWidth: Boolean get() = widthClass == WindowWidthClass.COMPACT
    val isCompactHeight: Boolean get() = heightClass == WindowHeightClass.COMPACT
    val isLandscape: Boolean get() = windowWidth > windowHeight

    /** 主列表底部留白：Compact 有底部导航栏保留原有 180dp，大屏侧栏模式仅需避让悬浮迷你播放条 */
    val listBottomPadding: Dp get() = if (useNavigationRail) 108.dp else 180.dp

    /** 发现页列表底部留白（Compact 保持原 148dp） */
    val discoverBottomPadding: Dp get() = if (useNavigationRail) 104.dp else 148.dp

    /** 页面通用水平内边距 */
    val screenHorizontalPadding: Dp
        get() = when (widthClass) {
            WindowWidthClass.COMPACT -> 20.dp
            WindowWidthClass.MEDIUM -> 24.dp
            WindowWidthClass.EXPANDED -> 28.dp
        }

    /** 发现页水平内边距（Compact 保持原 16dp） */
    val discoverHorizontalPadding: Dp
        get() = when (widthClass) {
            WindowWidthClass.COMPACT -> 16.dp
            WindowWidthClass.MEDIUM -> 24.dp
            WindowWidthClass.EXPANDED -> 28.dp
        }

    /** 发现页氛围色卡网格列数 */
    val discoverGridColumns: Int
        get() = when {
            contentWidth >= 920.dp -> 4
            contentWidth >= 560.dp -> 3
            else -> 2
        }

    /** 音乐库歌单卡片网格列数（1 = 手机单列原样） */
    val libraryPlaylistColumns: Int
        get() = when {
            contentWidth >= 920.dp -> 3
            contentWidth >= 560.dp -> 2
            else -> 1
        }

    /** 搜索页歌手 / 歌单结果网格列数 */
    val searchCardColumns: Int
        get() = when {
            contentWidth >= 920.dp -> 3
            contentWidth >= 560.dp -> 2
            else -> 1
        }

    /** 歌手主页专辑网格列数 */
    val artistAlbumColumns: Int
        get() = when {
            useTwoPaneDetail -> if (contentWidth >= 1060.dp) 2 else 1
            contentWidth >= 560.dp -> 2
            else -> 1
        }

    /** 搜索空态热搜榜是否采用双列排布 */
    val useTwoColumnHotSearch: Boolean get() = contentWidth >= 680.dp

    /** 音乐库顶部账号卡与「我喜欢+快捷入口」是否采用双列仪表盘 */
    val useLibraryDashboardTwoColumn: Boolean get() = contentWidth >= 680.dp

    /** 歌单详情 / 歌手主页 / 专辑详情是否启用左信息卡 + 右曲目列表双栏布局 */
    val useTwoPaneDetail: Boolean get() = contentWidth >= 760.dp && !isCompactHeight

    /** 详情页左侧固定信息栏宽度 */
    val detailSidePaneWidth: Dp
        get() = when {
            contentWidth >= 1040.dp -> 340.dp
            else -> 300.dp
        }

    /** 心动页是否采用左唱片播控 + 右常驻歌词双栏布局（心动页位于侧栏右侧，使用 contentWidth） */
    val useDualPaneHeartPlayer: Boolean
        get() = shouldUseDualPanePlayer(availableWidth = contentWidth, availableHeight = windowHeight)

    /** 全屏播放页是否采用左唱片播控 + 右常驻歌词双栏布局（全屏覆盖窗口，使用 windowWidth） */
    val useDualPaneFullPlayer: Boolean
        get() = shouldUseDualPanePlayer(availableWidth = windowWidth, availableHeight = windowHeight)

    /** 底部弹窗在大屏下的合理最大宽度 */
    val sheetMaxWidth: Dp get() = 560.dp

    /** 底部弹窗内滚动列表动态最大高度（横屏/矮屏防溢出） */
    val sheetListMaxHeight: Dp
        get() = (windowHeight * 0.54f).coerceIn(220.dp, 440.dp)
}

fun shouldUseDualPanePlayer(availableWidth: Dp, availableHeight: Dp): Boolean {
    return availableWidth >= 820.dp || (availableWidth >= 600.dp && availableWidth >= availableHeight * 1.05f)
}

fun computeAdaptiveLayout(windowWidthDp: Float, windowHeightDp: Float): AdaptiveLayoutInfo {
    val safeW = windowWidthDp.coerceAtLeast(1f)
    val safeH = windowHeightDp.coerceAtLeast(1f)
    val widthClass = when {
        safeW >= 840f -> WindowWidthClass.EXPANDED
        safeW >= 600f -> WindowWidthClass.MEDIUM
        else -> WindowWidthClass.COMPACT
    }
    val heightClass = when {
        safeH >= 900f -> WindowHeightClass.EXPANDED
        safeH >= 480f -> WindowHeightClass.MEDIUM
        else -> WindowHeightClass.COMPACT
    }
    val useNavigationRail = widthClass != WindowWidthClass.COMPACT
    // 矮横屏手机（如 844×390）优先使用紧凑侧轨以释放横向内容空间
    val useExpandedRail = widthClass == WindowWidthClass.EXPANDED && heightClass != WindowHeightClass.COMPACT
    val railWidth = when {
        !useNavigationRail -> 0.dp
        useExpandedRail -> 156.dp
        else -> 76.dp
    }
    val contentWidth = (safeW - railWidth.value).coerceAtLeast(1f).dp
    return AdaptiveLayoutInfo(
        windowWidth = safeW.dp,
        windowHeight = safeH.dp,
        widthClass = widthClass,
        heightClass = heightClass,
        useNavigationRail = useNavigationRail,
        useExpandedRail = useExpandedRail,
        railWidth = railWidth,
        contentWidth = contentWidth
    )
}

private val DefaultCompactAdaptiveLayout = computeAdaptiveLayout(390f, 844f)

val LocalAdaptiveLayout = staticCompositionLocalOf { DefaultCompactAdaptiveLayout }

/**
 * 大屏下自动居中限宽容器；手机 Compact 模式下直接占满全宽无额外开销。
 */
@Composable
fun AdaptiveCenteredBox(
    maxWidth: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val adaptive = LocalAdaptiveLayout.current
    if (adaptive.isCompactWidth) {
        Box(modifier = modifier.fillMaxWidth(), content = content)
    } else {
        Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxWidth),
                content = content
            )
        }
    }
}

/**
 * 大屏全高居中限宽容器（用于整页列表页在宽屏时保持舒适视觉阅读宽度）。
 */
@Composable
fun AdaptiveCenteredPage(
    maxWidth: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val adaptive = LocalAdaptiveLayout.current
    if (adaptive.isCompactWidth) {
        Box(modifier = modifier.fillMaxSize(), content = content)
    } else {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = maxWidth),
                content = content
            )
        }
    }
}
