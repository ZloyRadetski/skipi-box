// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Xray refuses a whole configuration for one outbound it cannot build; a balancer goes on without that member. */
class XrayRefusedMemberTest {
    private fun config(vararg members: String, fallback: String = members.first()) = """
        {"outbounds":[${members.joinToString(",") { """{"tag":"$it","protocol":"vless"}""" }},{"tag":"direct","protocol":"freedom"}],
         "routing":{"balancers":[{"tag":"proxy","selector":["proxy-policy-"],"strategy":{"type":"leastPing"},"fallbackTag":"$fallback"}],
                    "rules":[{"balancerTag":"proxy","network":"tcp"}]},
         "observatory":{"subjectSelector":["proxy-policy-"]}}
    """.trimIndent()

    private fun refusal(tag: String) =
        "failed to load xray config: infra/conf: failed to build outbound config with tag $tag > infra/conf: invalid \"publicKey\""

    private fun JsonObject.tags() = getValue("outbounds").jsonArray.map { it.jsonObject.getValue("tag").jsonPrimitive.content }
    private fun JsonObject.fallback() = getValue("routing").jsonObject.getValue("balancers").jsonArray.single()
        .jsonObject.getValue("fallbackTag").jsonPrimitive.content

    @Test
    fun theRefusedMemberLeavesAndTheRestStays() {
        val result = assertNotNull(xrayConfigWithoutRefusedMember(config("proxy-policy-1", "proxy-policy-12"), refusal("proxy-policy-12")))

        assertEquals("proxy-policy-12", result.refusedTag)
        val json = Json.parseToJsonElement(result.configJson).jsonObject
        assertEquals(listOf("proxy-policy-1", "direct"), json.tags())
        assertEquals("proxy-policy-1", json.fallback())
    }

    @Test
    fun aRefusedFallbackIsReplacedByAMemberThatStays() {
        val result = assertNotNull(xrayConfigWithoutRefusedMember(config("proxy-policy-1", "proxy-policy-12"), refusal("proxy-policy-1")))

        val json = Json.parseToJsonElement(result.configJson).jsonObject
        assertEquals(listOf("proxy-policy-12", "direct"), json.tags())
        assertEquals("proxy-policy-12", json.fallback())
    }

    @Test
    fun aRefusalAtTheEndOfTheMessageIsReadToo() {
        assertEquals(
            "proxy-policy-12",
            xrayConfigWithoutRefusedMember(
                config("proxy-policy-1", "proxy-policy-12"),
                "failed to build outbound config with tag proxy-policy-12",
            )?.refusedTag,
        )
    }

    @Test
    fun theLastMemberAServerOutsideABalancerAndOtherErrorsStayErrors() {
        assertNull(xrayConfigWithoutRefusedMember(config("proxy-policy-1"), refusal("proxy-policy-1")))
        assertNull(xrayConfigWithoutRefusedMember(config("proxy-policy-1", "proxy-policy-2"), refusal("direct")))
        assertNull(xrayConfigWithoutRefusedMember(config("proxy-policy-1", "proxy-policy-2"), refusal("proxy-policy-3")))
        assertNull(xrayConfigWithoutRefusedMember(config("proxy-policy-1", "proxy-policy-2"), "address already in use"))
        assertNull(xrayConfigWithoutRefusedMember("{\"xray\":1}", refusal("proxy-policy-1")))
        assertNull(xrayConfigWithoutRefusedMember("not json", refusal("proxy-policy-1")))
    }
}
