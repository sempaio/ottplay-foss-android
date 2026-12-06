package com.hasanege.materialtv.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class AuthUserInfoParserTest {

    @Test
    fun `parses user_info when auth is_trial and max_connections are integers or strings`() {
        val numericJson = """
            {"auth": 1, "username": "cliente1", "status": "Active", "is_trial": 0, "max_connections": 3}
        """.trimIndent()
        val parsedNumeric = AuthUserInfo.fromJsonObject(Json.parseToJsonElement(numericJson).jsonObject)
        assertEquals(1, parsedNumeric.auth)
        assertEquals("cliente1", parsedNumeric.username)
        assertEquals("Active", parsedNumeric.status)
        assertEquals("0", parsedNumeric.isTrial)
        assertEquals("3", parsedNumeric.maxConnections)

        val stringJson = """
            {"auth": "1", "username": "cliente2", "status": "Active", "is_trial": "0", "max_connections": "3"}
        """.trimIndent()
        val parsedString = AuthUserInfo.fromJsonObject(Json.parseToJsonElement(stringJson).jsonObject)
        assertEquals(1, parsedString.auth)
        assertEquals("3", parsedString.maxConnections)
    }
}
