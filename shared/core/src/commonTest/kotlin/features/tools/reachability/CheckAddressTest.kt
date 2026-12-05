// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools.reachability

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CheckAddressTest {
    @Test
    fun aBareDomainIsOpenedOverHttps() {
        assertEquals(CheckAddress.Web("https://chatgpt.com/"), CheckAddress.parse("chatgpt.com"))
        assertEquals(CheckAddress.Web("https://chatgpt.com/"), CheckAddress.parse("  ChatGPT.com  "))
    }

    @Test
    fun aLinkIsKeptAsGiven() {
        assertEquals(CheckAddress.Web("https://example.com/path?q=1"), CheckAddress.parse("https://example.com/path?q=1"))
        assertEquals(CheckAddress.Web("http://example.com/"), CheckAddress.parse("http://example.com/"))
    }

    @Test
    fun anAddressWithoutAPortIsConnectedToOn443() {
        assertEquals(CheckAddress.Socket("1.2.3.4", 443), CheckAddress.parse("1.2.3.4"))
        assertEquals(CheckAddress.Socket("1.2.3.4", 8443), CheckAddress.parse("1.2.3.4:8443"))
        assertEquals(CheckAddress.Socket("2001:db8::1", 443), CheckAddress.parse("2001:db8::1"))
        assertEquals(CheckAddress.Socket("2001:db8::1", 53), CheckAddress.parse("[2001:db8::1]:53"))
    }

    @Test
    fun aDomainWithAPortIsConnectedTo() {
        assertEquals(CheckAddress.Socket("example.com", 853), CheckAddress.parse("example.com:853"))
    }

    @Test
    fun nonsenseIsRefused() {
        assertNull(CheckAddress.parse(""))
        assertNull(CheckAddress.parse("not a host"))
        assertNull(CheckAddress.parse("1.2.3.4:70000"))
        assertNull(CheckAddress.parse("ftp://example.com"))
        assertNull(CheckAddress.parse("https://"))
    }

    @Test
    fun theHostIsWhatTheUserRecognises() {
        assertEquals("chatgpt.com", CheckAddress.Web("https://chatgpt.com/").host)
        assertEquals("example.com", CheckAddress.Web("https://example.com:8443/a").host)
        assertEquals("1.2.3.4", CheckAddress.Socket("1.2.3.4", 443).host)
    }

    @Test
    fun theSameAddressWrittenTwoWaysIsOneKey() {
        assertEquals(CheckAddress.parse("chatgpt.com")?.key, CheckAddress.parse("https://chatgpt.com/")?.key)
        assertEquals(CheckAddress.parse("1.2.3.4")?.key, CheckAddress.parse("1.2.3.4:443")?.key)
    }
}

class CheckAddressEndpointTest {
    @Test
    fun aWebAddressIsDialledOnItsSchemesPortUnlessItNamesOne() {
        assertEquals("chatgpt.com" to 443, CheckAddress.Web("https://chatgpt.com/").endpoint())
        assertEquals("example.com" to 80, CheckAddress.Web("http://example.com/a").endpoint())
        assertEquals("example.com" to 8443, CheckAddress.Web("https://example.com:8443/a").endpoint())
        assertEquals("1.2.3.4" to 853, CheckAddress.Socket("1.2.3.4", 853).endpoint())
    }
}
