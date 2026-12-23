// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.navigation

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.skipi.ui.anim.LocalDecorativeMotion
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Every top-level page stays composed, so a hidden one has to be told that it is hidden: otherwise the Home page's
 * connection waves keep ticking while the person is in Settings. And the pages that are not shown yet must not be
 * part of the first frame.
 */
class SkipiMainPagerTest {
    private val pages = SkipiMainDestination.entries

    private class Pages(start: SkipiMainDestination, parentMotion: Boolean = true) {
        val motion = mutableMapOf<SkipiMainDestination, Boolean>()
        val compositions = mutableMapOf<SkipiMainDestination, Int>()
        val pagerState = PagerState(currentPage = start.pageIndex) { SkipiMainDestination.entries.size }
        private var nanos = 0L
        val scene = ImageComposeScene(width = 300, height = 300, density = Density(1f)) {
            CompositionLocalProvider(LocalDecorativeMotion provides parentMotion) {
                SkipiMainPager(pagerState = pagerState) { destination ->
                    val moving = LocalDecorativeMotion.current
                    SideEffect {
                        motion[destination] = moving
                        compositions[destination] = (compositions[destination] ?: 0) + 1
                    }
                }
            }
        }

        fun frames(count: Int = 1) = repeat(count) {
            nanos += 16_000_000L
            scene.render(nanos).close()
        }
    }

    private fun pages(start: SkipiMainDestination, parentMotion: Boolean = true, block: Pages.() -> Unit) {
        val scene = Pages(start, parentMotion)
        try {
            scene.block()
        } finally {
            scene.scene.close()
        }
    }

    @Test
    fun onlyThePageOnScreenMayMove() = pages(SkipiMainDestination.Settings) {
        frames(4)

        assertEquals(pages.associateWith { it == SkipiMainDestination.Settings }, motion.toMap())
    }

    @Test
    fun aPagePartlySlidIntoViewMovesWithoutRecomposingOnEveryScrollFrame() = pages(SkipiMainDestination.Proxy) {
        frames(4)
        pagerState.requestScrollToPage(SkipiMainDestination.Proxy.pageIndex, 0.2f)
        frames(3)
        assertEquals(listOf(true, true, false), pages.map { motion[it] })
        val composed = compositions.toMap()

        pagerState.requestScrollToPage(SkipiMainDestination.Proxy.pageIndex, 0.3f)
        frames(3)
        pagerState.requestScrollToPage(SkipiMainDestination.Proxy.pageIndex, 0.4f)
        frames(3)

        assertEquals(composed, compositions.toMap(), "the pages recompose while sliding")
    }

    @Test
    fun aWindowOutOfUseStopsThePageOnScreenToo() = pages(SkipiMainDestination.Proxy, parentMotion = false) {
        frames(4)

        assertEquals(pages.associateWith { false }, motion.toMap())
    }

    @Test
    fun theFirstFrameComposesOnlyTheCurrentPageAndTheOthersFollow() = pages(SkipiMainDestination.Proxy) {
        frames(1)
        assertEquals(setOf(SkipiMainDestination.Proxy), compositions.keys.toSet())

        frames(2)
        assertEquals(pages.toSet(), compositions.keys.toSet())
    }

    @Test
    fun aPageCanBeSwitchedToRightAfterTheFirstFrame() = pages(SkipiMainDestination.Proxy) {
        frames(1)
        pagerState.requestScrollToPage(SkipiMainDestination.Settings.pageIndex)
        frames(3)

        assertEquals(SkipiMainDestination.Settings.pageIndex, pagerState.currentPage)
        assertEquals(true, motion[SkipiMainDestination.Settings])
        assertEquals(pages.toSet(), compositions.keys.toSet())
    }
}
