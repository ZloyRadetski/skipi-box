// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.server.editor

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.proxy_editor_transport_type
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import features.proxy.server.model.V2RayParameters
import features.proxy.server.model.V2RayTransportRaw
import features.proxy.server.model.V2RayTransportXdrive
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class V2RayTransportEditorStateTest {
    private var allowXdrive by mutableStateOf(false)

    private fun ComposeUiTest.show(params: V2RayParameters) {
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                val allowed = allowXdrive
                LazyColumn(Modifier.size(600.dp, 700.dp)) { v2rayServerTransport(params, allowed) }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.openTransportTypeMenu() {
        onNodeWithText(runBlocking { getString(Res.string.proxy_editor_transport_type) }).performClick()
        waitForIdle()
    }

    @Test
    fun theTransportMenuFollowsWhetherXdriveIsAllowed() = runComposeUiTest {
        show(V2RayParameters(type = V2RayTransportRaw))

        allowXdrive = true
        waitForIdle()
        openTransportTypeMenu()

        onNodeWithText(V2RayTransportXdrive).assertExists()
    }

    @Test
    fun anXdriveServerWithoutAServiceStoresTheOneItShows() = runComposeUiTest {
        allowXdrive = true
        val params = V2RayParameters(type = V2RayTransportXdrive)

        show(params)

        assertEquals("google-drive", params.xdService)
    }

    @Test
    fun choosingXdriveStoresTheShownService() = runComposeUiTest {
        allowXdrive = true
        val params = V2RayParameters(type = V2RayTransportRaw)
        show(params)
        assertNull(params.xdService)

        openTransportTypeMenu()
        onNodeWithText(V2RayTransportXdrive).performClick()
        waitForIdle()

        assertEquals(V2RayTransportXdrive, params.type)
        assertEquals("google-drive", params.xdService)
    }
}
