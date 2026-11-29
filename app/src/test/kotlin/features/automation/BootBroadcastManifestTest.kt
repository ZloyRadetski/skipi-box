// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.automation

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class BootBroadcastManifestTest {
    @Test
    fun theBootReceiverListensOnlyForBroadcastsTheSystemProtects() {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val manifest = factory.newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        val receivers = manifest.getElementsByTagName("receiver")
        val bootReceiver = (0 until receivers.length)
            .map { receivers.item(it) as Element }
            .single { it.getAttributeNS(AndroidNamespace, "name") == "features.automation.BootReceiver" }
        val actions = bootReceiver.getElementsByTagName("action")

        // Any application may send the QUICKBOOT_POWERON actions.
        assertEquals(
            setOf("android.intent.action.BOOT_COMPLETED", "android.intent.action.MY_PACKAGE_REPLACED"),
            (0 until actions.length)
                .map { (actions.item(it) as Element).getAttributeNS(AndroidNamespace, "name") }
                .toSet(),
        )
    }
}

private const val AndroidNamespace = "http://schemas.android.com/apk/res/android"
