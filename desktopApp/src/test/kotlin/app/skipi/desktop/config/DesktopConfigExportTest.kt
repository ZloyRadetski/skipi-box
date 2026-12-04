// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.config.TrafficConfigImportInput
import features.config.parseTrafficConfigImportInput
import utils.encodeBase64
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertIs

class DesktopConfigExportTest {
    @Test
    fun anExportedProfileCarriesItsSettingsAndCanBePastedBack() {
        val stored = DesktopStoredConfig(id = 1, name = "Дом", content = "[Rule]\nDOMAIN-SUFFIX,ozon.ru,DIRECT\nFINAL,PROXY\n")

        val exported = stored.exportedDocument()

        assertContains(exported, "DOMAIN-SUFFIX,ozon.ru,DIRECT")
        assertContains(exported, "profile-name = Дом")
        val pasted = assertIs<TrafficConfigImportInput.Document>(parseTrafficConfigImportInput(exported.encodeBase64()))
        val imported = DesktopConfigLibraries.importDocument(
            library = DesktopConfigLibrary(),
            content = pasted.content,
            activate = false,
            fallbackName = "Imported",
            sourceUrl = "",
        )
        assertContains(imported.configs.last().content, "DOMAIN-SUFFIX,ozon.ru,DIRECT")
    }
}
