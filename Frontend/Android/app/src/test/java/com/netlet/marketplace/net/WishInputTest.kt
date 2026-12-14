package com.netlet.marketplace.net

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a list's item and its number are sent as: the server keeps a note it is not sent, so an emptied note is sent as null. */
class WishInputTest {
    @Test fun anEmptiedNoteClearsIt() {
        assertEquals(WishApi.NoteChange.Clear, WishApi.NoteChange.of("   \n"))
        val sent = WishApi.addItemInput(24, "10", WishApi.NoteChange.of(" "))
        assertTrue("the note must be sent to be cleared", sent.containsKey("note"))
        assertEquals(JsonNull, sent["note"])
    }

    @Test fun aNoteIsTrimmedAndHeldToItsCeiling() {
        assertEquals(WishApi.NoteChange.Set("Size M"), WishApi.NoteChange.of("  Size M \n"))
        val long = WishApi.NoteChange.of("x".repeat(400)) as WishApi.NoteChange.Set
        assertEquals(WishApi.NoteChange.MAX_NOTE, long.text.length)
        assertEquals(JsonPrimitive("Size M"), WishApi.addItemInput(24, "10", WishApi.NoteChange.Set("Size M"))["note"])
    }

    @Test fun addingAProductKeepsTheNoteItHas() {
        val sent = WishApi.addItemInput(24, "10")
        assertFalse(sent.containsKey("note"))
        assertEquals(JsonPrimitive(24), sent["listId"])
        assertEquals(JsonPrimitive("10"), sent["productId"])
    }

    @Test fun theNumberIsSentOrNulled() {
        assertEquals(JsonPrimitive("+96555001122"), WishApi.phoneInput("+96555001122")["phone"])
        val cleared = WishApi.phoneInput(null)
        assertTrue(cleared.containsKey("phone"))
        assertEquals(JsonNull, cleared["phone"])
    }
}
