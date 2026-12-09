package com.netlet.marketplace.model

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Fraud watch's words: a risk level said only when it is not low, a figure
 * written as it reads, and why a review waits — the iPhone's `FraudWords`,
 * `Figure.written` and `WaitingReview.reasonKey`.
 */
class FraudWordsTest {
    @Test fun lowSaysNothing() {
        assertEquals("admin.riskHigh", FraudWords.risk("high"))
        assertEquals("admin.riskWatch", FraudWords.risk("watch"))
        assertNull(FraudWords.risk("low"))
    }

    @Test fun aFigureReadsAsItWasMeant() {
        assertEquals("47", FraudWords.written(JsonPrimitive(47)))
        assertEquals("47", FraudWords.written(JsonPrimitive(47.0)))
        assertEquals("2.5", FraudWords.written(JsonPrimitive(2.5)))
        assertEquals("268.750", FraudWords.written(JsonPrimitive("268.750")))
    }

    @Test fun aHeldReviewSaysWhyInWords() {
        assertEquals("review.holdPhotos", FraudWords.holdKey("photos"))
        assertEquals("review.holdChecking", FraudWords.holdKey("checking"))
        assertEquals("review.holdSuspicious", FraudWords.hiddenReasonKey("held:suspicious"))
        assertEquals("review.holdEdited", FraudWords.hiddenReasonKey("held: edited by its author"))
        assertNull(FraudWords.hiddenReasonKey("abusive"))
        assertEquals("admin.riskCash", FraudWords.orderSignal("highValueCash"))
        assertEquals("admin.riskWatch", FraudWords.orderSignal("somethingNew"))
    }
}
