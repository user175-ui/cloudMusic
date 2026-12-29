package com.cloudpulse.music.ui.theme

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {

    @Test
    fun phonePortrait_keepsOriginalCompactLayout() {
        val layout = computeAdaptiveLayout(windowWidthDp = 390f, windowHeightDp = 844f)

        assertEquals(WindowWidthClass.COMPACT, layout.widthClass)
        assertEquals(WindowHeightClass.MEDIUM, layout.heightClass)
        assertFalse(layout.useNavigationRail)
        assertFalse(layout.useExpandedRail)
        assertEquals(0.dp, layout.railWidth)
        assertEquals(390.dp, layout.contentWidth)
        assertEquals(2, layout.discoverGridColumns)
        assertEquals(1, layout.libraryPlaylistColumns)
        assertEquals(1, layout.searchCardColumns)
        assertFalse(layout.useTwoColumnHotSearch)
        assertFalse(layout.useLibraryDashboardTwoColumn)
        assertFalse(layout.useTwoPaneDetail)
        assertFalse(layout.useDualPaneHeartPlayer)
        assertFalse(layout.useDualPaneFullPlayer)
        assertEquals(180.dp, layout.listBottomPadding)
        assertEquals(148.dp, layout.discoverBottomPadding)
    }

    @Test
    fun phoneLandscape_usesCompactRailAndDualPanePlayerWithoutTwoPaneDetail() {
        val layout = computeAdaptiveLayout(windowWidthDp = 844f, windowHeightDp = 390f)

        assertEquals(WindowWidthClass.EXPANDED, layout.widthClass)
        assertEquals(WindowHeightClass.COMPACT, layout.heightClass)
        assertTrue(layout.useNavigationRail)
        // 矮横屏手机不展开宽侧栏，最大化内容宽度
        assertFalse(layout.useExpandedRail)
        assertEquals(76.dp, layout.railWidth)
        assertEquals(768.dp, layout.contentWidth)
        assertTrue(layout.useDualPaneHeartPlayer)
        assertTrue(layout.useDualPaneFullPlayer)
        assertFalse(layout.useTwoPaneDetail)
        assertTrue(layout.sheetListMaxHeight in 220.dp..260.dp)
    }

    @Test
    fun foldableUnfoldedPortrait_usesCompactRailAndMultiColumnGrids() {
        val layout = computeAdaptiveLayout(windowWidthDp = 680f, windowHeightDp = 840f)

        assertEquals(WindowWidthClass.MEDIUM, layout.widthClass)
        assertTrue(layout.useNavigationRail)
        assertFalse(layout.useExpandedRail)
        assertEquals(76.dp, layout.railWidth)
        assertEquals(604.dp, layout.contentWidth)
        assertEquals(3, layout.discoverGridColumns)
        assertEquals(2, layout.libraryPlaylistColumns)
        assertEquals(2, layout.searchCardColumns)
        assertFalse(layout.useDualPaneHeartPlayer)
        assertFalse(layout.useDualPaneFullPlayer)
        assertFalse(layout.useTwoPaneDetail)
    }

    @Test
    fun tabletPortrait_usesCompactRailAndCenteredSinglePaneDetailAndPlayer() {
        val layout = computeAdaptiveLayout(windowWidthDp = 800f, windowHeightDp = 1280f)

        assertEquals(WindowWidthClass.MEDIUM, layout.widthClass)
        assertEquals(WindowHeightClass.EXPANDED, layout.heightClass)
        assertTrue(layout.useNavigationRail)
        assertFalse(layout.useExpandedRail)
        assertEquals(724.dp, layout.contentWidth)
        assertEquals(3, layout.discoverGridColumns)
        assertEquals(2, layout.libraryPlaylistColumns)
        assertTrue(layout.useTwoColumnHotSearch)
        assertTrue(layout.useLibraryDashboardTwoColumn)
        assertFalse(layout.useTwoPaneDetail)
        assertFalse(layout.useDualPaneHeartPlayer)
    }

    @Test
    fun tablet10InchLandscape_enablesExpandedRailAndTwoPaneLayouts() {
        val layout = computeAdaptiveLayout(windowWidthDp = 960f, windowHeightDp = 600f)

        assertEquals(WindowWidthClass.EXPANDED, layout.widthClass)
        assertEquals(WindowHeightClass.MEDIUM, layout.heightClass)
        assertTrue(layout.useNavigationRail)
        assertTrue(layout.useExpandedRail)
        assertEquals(156.dp, layout.railWidth)
        assertEquals(804.dp, layout.contentWidth)
        assertEquals(3, layout.discoverGridColumns)
        assertEquals(2, layout.libraryPlaylistColumns)
        assertTrue(layout.useTwoColumnHotSearch)
        assertTrue(layout.useLibraryDashboardTwoColumn)
        assertTrue(layout.useTwoPaneDetail)
        assertEquals(300.dp, layout.detailSidePaneWidth)
        assertTrue(layout.useDualPaneHeartPlayer)
        assertTrue(layout.useDualPaneFullPlayer)
    }

    @Test
    fun tablet11InchLandscape_enablesFourColumnDiscoverAndWideDetailSidePane() {
        val layout = computeAdaptiveLayout(windowWidthDp = 1280f, windowHeightDp = 800f)

        assertEquals(WindowWidthClass.EXPANDED, layout.widthClass)
        assertTrue(layout.useExpandedRail)
        assertEquals(1124.dp, layout.contentWidth)
        assertEquals(4, layout.discoverGridColumns)
        assertEquals(3, layout.libraryPlaylistColumns)
        assertEquals(3, layout.searchCardColumns)
        assertEquals(2, layout.artistAlbumColumns)
        assertTrue(layout.useTwoColumnHotSearch)
        assertTrue(layout.useLibraryDashboardTwoColumn)
        assertTrue(layout.useTwoPaneDetail)
        assertEquals(340.dp, layout.detailSidePaneWidth)
        assertTrue(layout.useDualPaneHeartPlayer)
        assertTrue(layout.useDualPaneFullPlayer)
    }
}
