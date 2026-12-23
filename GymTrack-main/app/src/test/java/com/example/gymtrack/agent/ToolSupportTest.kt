package com.example.gymtrack.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolSupportTest {

    @Test
    fun requireStringTrimsAndRejectsMissingBlankWrongTypeAndTooLong() {
        assertEquals("Squat", mapOf("n" to "  Squat ").requireString("n"))
        assertThrows(ToolArgumentException::class.java) { emptyMap<String, Any?>().requireString("n") }
        assertThrows(ToolArgumentException::class.java) { mapOf("n" to "   ").requireString("n") }
        assertThrows(ToolArgumentException::class.java) { mapOf("n" to 5).requireString("n") }
        val tooLong = assertThrows(ToolArgumentException::class.java) { mapOf("n" to "abcdef").requireString("n", 5) }
        assertTrue(tooLong.message!!.contains("at most 5"))
    }

    @Test
    fun optionalStringIsNullForMissingOrBlank() {
        assertNull(emptyMap<String, Any?>().optionalString("x"))
        assertNull(mapOf("x" to "  ").optionalString("x"))
        assertEquals("hi", mapOf("x" to " hi ").optionalString("x"))
        assertThrows(ToolArgumentException::class.java) { mapOf("x" to 3).optionalString("x") }
    }

    @Test
    fun requireIntAcceptsWholeNumbersInRangeInAnyJsonForm() {
        assertEquals(3, mapOf("s" to 3).requireInt("s", 1..10))
        assertEquals(3, mapOf("s" to 3L).requireInt("s", 1..10))
        assertEquals(3, mapOf("s" to 3.0).requireInt("s", 1..10))
        assertEquals(3, mapOf("s" to " 3 ").requireInt("s", 1..10))
    }

    @Test
    fun requireIntRejectsOutOfRangeFractionsAndGarbage() {
        assertThrows(ToolArgumentException::class.java) { mapOf("s" to 0).requireInt("s", 1..10) }
        assertThrows(ToolArgumentException::class.java) { mapOf("s" to 11).requireInt("s", 1..10) }
        assertThrows(ToolArgumentException::class.java) { mapOf("s" to 2.5).requireInt("s", 1..10) }
        assertThrows(ToolArgumentException::class.java) { mapOf("s" to "many").requireInt("s", 1..10) }
        assertThrows(ToolArgumentException::class.java) { emptyMap<String, Any?>().requireInt("s", 1..10) }
        assertThrows(ToolArgumentException::class.java) { mapOf("s" to true).requireInt("s", 1..10) }
    }

    @Test
    fun optionalIntUsesTheDefaultOnlyWhenMissing() {
        assertEquals(5, emptyMap<String, Any?>().optionalInt("limit", 1..10, 5))
        assertEquals(7, mapOf("limit" to 7).optionalInt("limit", 1..10, 5))
        assertThrows(ToolArgumentException::class.java) { mapOf("limit" to 99).optionalInt("limit", 1..10, 5) }
    }

    @Test
    fun requireLongReadsIds() {
        assertEquals(42L, mapOf("id" to 42).requireLong("id"))
        assertEquals(42L, mapOf("id" to "42").requireLong("id"))
        assertThrows(ToolArgumentException::class.java) { emptyMap<String, Any?>().requireLong("id") }
    }

    @Test
    fun optionalDoubleChecksRangeAndType() {
        assertNull(emptyMap<String, Any?>().optionalDouble("w", 0.0, 100.0))
        assertEquals(42.5, mapOf("w" to 42.5).optionalDouble("w", 0.0, 100.0)!!, 0.0)
        assertEquals(40.0, mapOf("w" to 40).optionalDouble("w", 0.0, 100.0)!!, 0.0)
        assertThrows(ToolArgumentException::class.java) { mapOf("w" to -1.0).optionalDouble("w", 0.0, 100.0) }
        assertThrows(ToolArgumentException::class.java) { mapOf("w" to 101).optionalDouble("w", 0.0, 100.0) }
        assertThrows(ToolArgumentException::class.java) { mapOf("w" to "heavy").optionalDouble("w", 0.0, 100.0) }
    }

    @Test
    fun objectListsAreValidated() {
        val ok = mapOf("days" to listOf(mapOf("a" to 1), mapOf("a" to 2)))
        assertEquals(2, ok.requireObjectList("days", 7).size)
        assertThrows(ToolArgumentException::class.java) { emptyMap<String, Any?>().requireObjectList("days", 7) }
        assertThrows(ToolArgumentException::class.java) { mapOf("days" to emptyList<Any>()).requireObjectList("days", 7) }
        assertThrows(ToolArgumentException::class.java) { mapOf("days" to listOf("x")).requireObjectList("days", 7) }
        assertThrows(ToolArgumentException::class.java) { ok.requireObjectList("days", 1) }
        assertTrue(emptyMap<String, Any?>().optionalObjectList("e", 3).isEmpty())
    }

    @Test
    fun canonicalJsonIgnoresKeyOrderAndNumberType() {
        val a = mapOf("a" to 1, "b" to listOf(1, 2), "c" to mapOf("x" to "y"))
        val b = mapOf("c" to mapOf("x" to "y"), "b" to listOf(1.0, 2.0), "a" to 1L)
        assertEquals(canonicalJson(a), canonicalJson(b))
        assertTrue(canonicalJson(mapOf("a" to 1)) != canonicalJson(mapOf("a" to 2)))
        assertTrue(canonicalJson(mapOf("a" to "1")) != canonicalJson(mapOf("a" to 1)))
    }

    @Test
    fun schemaBuildersProduceAnObjectSchema() {
        val schema = Schema.obj(
            mapOf("day" to Schema.integer("id"), "w" to Schema.string("weekday", listOf("MONDAY"))),
            required = listOf("day")
        )
        assertEquals("object", schema["type"])
        assertEquals(listOf("day"), schema["required"])
        @Suppress("UNCHECKED_CAST")
        val props = schema["properties"] as Map<String, Map<String, Any?>>
        assertEquals("integer", props["day"]!!["type"])
        assertEquals(listOf("MONDAY"), props["w"]!!["enum"])
    }

    @Test
    fun registryIsAnAllowListWithUniqueNames() {
        val registry = ToolRegistry(listOf(FakeTool("a"), FakeTool("b")))
        assertEquals(listOf("a", "b"), registry.names)
        assertNull(registry.find("c"))
        assertEquals("a", registry.find("a")!!.spec.name)
        assertThrows(IllegalArgumentException::class.java) { ToolRegistry(listOf(FakeTool("a"), FakeTool("a"))) }
    }

    @Test
    fun clipShortensLongDatabaseText() {
        assertEquals("abc", "abc".clip(5))
        assertEquals("abc…", "abcdefgh".clip(4))
    }

    @Test
    fun onlyReadOnlyRiskSkipsConfirmation() {
        assertEquals(false, ToolRisk.READ_ONLY.requiresConfirmation)
        assertEquals(true, ToolRisk.WRITE.requiresConfirmation)
        assertEquals(true, ToolRisk.DESTRUCTIVE.requiresConfirmation)
    }
}
