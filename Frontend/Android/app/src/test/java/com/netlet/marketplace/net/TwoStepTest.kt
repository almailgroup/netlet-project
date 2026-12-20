package com.netlet.marketplace.net

import com.netlet.marketplace.core.AdminDeviceSecret
import com.netlet.marketplace.model.SellerIdentity
import com.netlet.marketplace.ui.account.SecondStepRules
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Two-step sign-in on Android, the iPhone's `NetworkingTests` and
 * `ViewModelTests` for it: a right password on an account with two-step on
 * is answered with a ticket, never a session; the ticket and the
 * authenticator's code sign in; and an account two-step is required of and
 * not set up yet is held back in the portal.
 */
class TwoStepTest {
    private class Stub(private val answer: (HttpRequest) -> HttpResponse) : Transport {
        val sent = mutableListOf<HttpRequest>()
        override suspend fun send(request: HttpRequest): HttpResponse {
            sent += request
            return answer(request)
        }
    }

    private val asked = """{"error":{"json":{"message":"auth.twoStepNeeded","code":-32001,"data":{"code":"UNAUTHORIZED","httpStatus":401,"path":"auth.login","twoStepTicket":"t.ticket-from-the-server"}}}}"""

    @Test fun aRightPasswordWithTwoStepOnIsAnsweredWithItsTicket() = runBlocking {
        val stub = Stub { HttpResponse(401, asked) }
        val client = TrpcClient("https://netlet.net", stub, retryPauseMs = 0)
        try {
            client.call(AccountApi.signIn, AccountApi.SignIn("noura@shop.test", "a long passphrase", true))
            fail("signed in without the second step")
        } catch (failure: ApiError.TwoStepNeeded) {
            assertEquals("t.ticket-from-the-server", failure.ticket)
            assertEquals("auth.twoStepNeeded", failure.sayKey)
            assertFalse("a ticket is never asked for twice", failure.worthAnotherTry)
        }
        assertEquals("asked once", 1, stub.sent.size)
    }

    @Test fun theSameMessageWithNoTicketIsAnOrdinaryRefusal() = runBlocking {
        val stub = Stub { HttpResponse(401, """{"error":{"json":{"message":"auth.twoStepNeeded","code":-32001,"data":{"code":"UNAUTHORIZED","httpStatus":401}}}}""") }
        val client = TrpcClient("https://netlet.net", stub, retryPauseMs = 0)
        try {
            client.call(AccountApi.signIn, AccountApi.SignIn("noura@shop.test", "a long passphrase", true))
            fail("no refusal")
        } catch (failure: ApiError) {
            assertTrue("a refusal with no ticket is not the second step", failure is ApiError.Server)
            assertEquals(401, (failure as ApiError.Server).status)
        }
    }

    @Test fun theTicketAndTheCodeSignIn() = runBlocking {
        val stub = Stub { HttpResponse(200, """{"result":{"data":{"json":{"id":2,"email":"noura@shop.test","name":"Noura Al-Sabah","role":"user","portal":null,"usedBackupCode":true}}}}""") }
        val client = TrpcClient("https://netlet.net", stub, retryPauseMs = 0)
        val answer = client.call(AccountApi.twoStepVerify, AccountApi.TwoStepVerify("t.ticket-from-the-server", "ABCD-2345"))
        assertEquals(2, answer.user.id)
        assertEquals("noura@shop.test", answer.user.email)
        assertTrue(answer.usedBackupCode)
        val body = stub.sent.single().body.orEmpty()
        assertTrue(body, stub.sent.single().url.endsWith("/api/trpc/auth.twoStepVerify"))
        assertTrue(body, body.contains("\"ticket\":\"t.ticket-from-the-server\"") && body.contains("\"code\":\"ABCD-2345\""))
    }

    @Test fun theAppsCodeIsSixDigitsAndABackupCodeIsAsTyped() {
        assertEquals("123456", SecondStepRules.appCode("١٢٣ ٤٥٦"))
        assertEquals("123456", SecondStepRules.appCode("123-4567"))
        assertEquals("the app's code, never the email's sentence", "twoStep.codeShape", SecondStepRules.problem("", usesBackup = false))
        assertEquals("twoStep.codeShape", SecondStepRules.problem("1234", usesBackup = false))
        assertNull(SecondStepRules.problem("١٢٣٤٥٦", usesBackup = false))
        assertEquals("twoStep.backupRequired", SecondStepRules.problem("   ", usesBackup = true))
        assertNull(SecondStepRules.problem("abcd-2345", usesBackup = true))
        assertEquals("abcd-2345", SecondStepRules.sent("  abcd-2345 ", usesBackup = true))
        assertEquals("123456", SecondStepRules.sent("١٢٣٤٥٦", usesBackup = false))
    }

    @Test fun anAccountWaitingOnTwoStepIsHeldBackInThePortal() {
        val store = SellerIdentity(kind = "customer", userId = 2, twoStepNeeded = "vendor")
        assertTrue("the portal is still its door", store.inPortal)
        assertTrue(store.heldBack)
        assertFalse("a store's owner carries no device secret", AdminDeviceSecret.carries(store))
        val admin = SellerIdentity(kind = "customer", userId = 1, twoStepNeeded = "admin")
        assertTrue(admin.heldBack)
        assertTrue("an administrator's install carries its secret", AdminDeviceSecret.carries(admin))
        val shopper = SellerIdentity(kind = "customer", userId = 3)
        assertFalse(shopper.inPortal)
        assertFalse(shopper.heldBack)
    }
}
