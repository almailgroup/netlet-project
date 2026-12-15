package com.netlet.marketplace.model

import com.netlet.marketplace.model.ChatPiece.Ask
import com.netlet.marketplace.model.ChatPiece.Search
import com.netlet.marketplace.model.ChatPiece.Text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** `Shared/ai/chatText.test.ts`, case for case. */
class ChatTextTest {
    @Test fun searchMarkersBecomeShelvesAndTheWordsAroundThemStay() {
        assertEquals(
            listOf(Text("Look in Electronics."), Search("wireless earbuds"), Search("سماعات بلوتوث"), Text("Compare battery life.")),
            ChatText.pieces("Look in Electronics.\n[[search: wireless earbuds]]\n[[ search : سماعات بلوتوث ]]\nCompare battery life."),
        )
    }

    @Test fun plainTextWithNoMarker() {
        assertEquals(listOf(Text("Returns are free within 14 days.")), ChatText.pieces("Returns are free within 14 days."))
    }

    @Test fun aMarkerThatIsNotAPlainSearchIsDropped() {
        for (bad in listOf("[[search: call 99887766]]", "[[search: noura@gmail.com]]", "[[search: <script>]]", "[[search: ${"x".repeat(80)}]]", "[[search: https://evil.example]]")) {
            assertEquals(bad, listOf(Text("Try this.")), ChatText.pieces("Try this.\n$bad"))
        }
    }

    @Test fun atMostThreeSearchesEachOnce() {
        val answer = listOf("a", "b", "b", "c", "d").joinToString("\n") { "[[search: $it]]" }
        assertEquals(listOf("a", "b", "c"), ChatText.pieces(answer).filterIsInstance<Search>().map { it.term })
    }

    @Test fun aMarkerStillBeingWrittenIsHeldBack() {
        assertEquals(listOf(Text("Try these:")), ChatText.pieces("Try these:\n[[sea", streaming = true))
        assertEquals(listOf(Text("Try these:")), ChatText.pieces("Try these:\n[[search: ear", streaming = true))
        assertEquals(listOf(Text("Try these:"), Search("earbuds")), ChatText.pieces("Try these:\n[[search: earbuds]]", streaming = true))
    }

    @Test fun followUpQuestionsBesideTheSearches() {
        assertEquals(
            listOf(Text("It charges by USB-C."), Search("usb-c charger"), Ask("How long does the battery last?"), Ask("هل يأتي بضمان؟")),
            ChatText.pieces("It charges by USB-C.\n[[search: usb-c charger]]\n[[ask: How long does the battery last?]]\n[[ ASK : هل يأتي بضمان؟ ]]"),
        )
    }

    @Test fun aQuestionThatIsNotAPlainQuestionIsDropped() {
        for (bad in listOf("[[ask: Call 99887766?]]", "[[ask: Email noura@gmail.com?]]", "[[ask: <b>Is it</b>?]]", "[[ask: ${"why ".repeat(30)}?]]", "[[ask: Is it at www.example.com?]]", "[[ask: ?]]")) {
            assertEquals(bad, listOf(Text("Sure.")), ChatText.pieces("Sure.\n$bad"))
        }
    }

    @Test fun atMostThreeQuestionsEachOnceApartFromTheSearches() {
        val answer = (listOf("[[search: a]]") + listOf("One?", "Two?", "two?", "Three?", "Four?").map { "[[ask: $it]]" }).joinToString("\n")
        val pieces = ChatText.pieces(answer)
        assertEquals(1, pieces.filterIsInstance<Search>().size)
        assertEquals(listOf("One?", "Two?", "Three?"), pieces.filterIsInstance<Ask>().map { it.question })
    }

    @Test fun aQuestionStillBeingWrittenIsHeldBack() {
        assertEquals(listOf(Text("Yes.")), ChatText.pieces("Yes.\n[[ask: Does it", streaming = true))
    }

    private val starters = listOf("What is this?", "What comes in the box?", "Who is it for?", "Explain the specifications")
    private fun answer(text: String, state: String = "done") = ChatText.Turn(false, text, state)
    private fun asked(text: String) = ChatText.Turn(true, text)

    @Test fun theStartersBeforeAnythingIsAsked() {
        assertEquals(starters to false, ChatText.nextQuestions(emptyList(), starters))
    }

    @Test fun nothingWhileAQuestionWaitsOrAnAnswerArrives() {
        assertEquals(emptyList<String>(), ChatText.nextQuestions(listOf(asked("What is this?")), starters).first)
        assertEquals(emptyList<String>(), ChatText.nextQuestions(listOf(asked("What is this?"), answer("A watch. [[ask: Is it", "streaming")), starters).first)
    }

    @Test fun theAnswersOwnQuestionsOnceItIsWhole() {
        assertEquals(
            listOf("Is it waterproof?", "Does it work with an iPhone?") to true,
            ChatText.nextQuestions(listOf(asked("What is this?"), answer("A watch.\n[[ask: Is it waterproof?]]\n[[ask: Does it work with an iPhone?]]")), starters),
        )
    }

    @Test fun neverAQuestionAlreadyAsked() {
        val turns = listOf(asked("Is it waterproof?"), answer("Yes.\n[[ask: is it waterproof?]]\n[[ask: How long does the battery last?]]"))
        assertEquals(listOf("How long does the battery last?"), ChatText.nextQuestions(turns, starters).first)
    }

    @Test fun theStartersNotYetAskedWhenTheAnswerOffersNothingNew() {
        val turns = listOf(asked("What is this?"), answer("A watch.\n[[ask: What is this?]]"))
        assertEquals(starters.subList(1, 1 + ChatText.MAX_ASKS) to false, ChatText.nextQuestions(turns, starters))
    }

    @Test fun noFollowUpsFromAnAnswerStoppedBlockedOrLost() {
        for (state in listOf("stopped", "blocked", "failed")) {
            val turns = listOf(asked("What is this?"), answer("A watch.\n[[ask: Is it waterproof?]]", state))
            assertFalse(state, ChatText.nextQuestions(turns, starters).second)
        }
    }

    // The welcome and reading aloud, on chatText.test.ts's own cases.
    @Test fun thePartOfTheDayIsTheShoppersOwnClock() {
        val hours = listOf(0, 4, 5, 11, 12, 16, 17, 23)
        assertEquals(
            listOf("evening", "evening", "morning", "morning", "afternoon", "afternoon", "evening", "evening"),
            hours.map { ChatText.partOfDay(it) },
        )
    }

    @Test fun theWelcomeGreetsByTheFirstNameOrNoName() {
        assertEquals("Noura", ChatText.greetingName("Noura Al-Sabah"))
        assertEquals("نورة", ChatText.greetingName("  نورة الصباح "))
        for (name in listOf(null, "   ", "noura@example.com", "x".repeat(41))) assertEquals(name, null, ChatText.greetingName(name))
    }

    @Test fun anAnswerIsReadWithoutItsMarkersOrBullets() {
        assertEquals(
            "Two good options:\nWireless earbuds\nA speaker",
            ChatText.spokenAnswer("Two good options:\n- Wireless earbuds\n- A speaker\n\n[[search: wireless earbuds]]\n[[ask: Are they waterproof?]]"),
        )
        assertEquals("", ChatText.spokenAnswer("[[search: lamps]]"))
    }
}
