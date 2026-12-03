package com.akilimo.mobile.network.dto

import com.akilimo.mobile.data.PendingRecommendation
import com.akilimo.mobile.network.parseApiError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueuedRecommendationParsingTest {

    @Test
    fun `queued 503 body is parsed with message and request id`() {
        val raw = """{"message":"We are preparing your advice.","status":503,"queued":true,"request_id":"abc-123","retry_after":30}"""
        val error = parseApiError(raw)!!
        assertTrue(error.isQueued)
        assertEquals("We are preparing your advice.", error.message)
        assertEquals("abc-123", error.requestId)
        assertEquals(30, error.retryAfter)
    }

    @Test
    fun `plain 503 error is not queued`() {
        assertFalse(parseApiError("""{"error":"down","status":503}""")!!.isQueued)
        assertFalse(parseApiError("""{"queued":true,"message":"x"}""")!!.isQueued)
    }

    @Test
    fun `message with request id is tolerated and null when absent`() {
        val json = """{"id":"1","type":"advice","title":"t","body":"b","target":"recommendations","request_id":"r1","created_at":null}"""
        val adapter = com.squareup.moshi.Moshi.Builder().build().adapter(MessageDto::class.java)
        assertEquals("r1", adapter.fromJson(json)!!.requestId)
        assertNull(adapter.fromJson("""{"id":"2","request_id":null,"extra":1}""")!!.requestId)
    }

    @Test
    fun `completed poll gives the normal answer`() {
        val raw = """{"request_id":"r1","status":"success","version":"1.0","data":{"rec_type":"FR","recommendation":"Apply NPK","data":{},"fertilizer_rates":[]},"compute_status":"completed"}"""
        val poll = parsePollResponse(raw)!!
        assertTrue(poll.isCompleted)
        val answer = poll.toRecommendationResponse("fallback")!!
        assertEquals("r1", answer.requestId)
        assertEquals("FR", answer.data.recType)
        assertEquals("Apply NPK", answer.data.recommendation)
    }

    @Test
    fun `queued poll with empty data array does not throw`() {
        val poll = parsePollResponse("""{"status":"queued","compute_status":"queued","data":[],"retry_after":30}""")!!
        assertFalse(poll.isCompleted)
        assertFalse(poll.isFailed)
        assertNull(poll.toRecommendationResponse("x"))
        assertNotNull(parsePollResponse("""{"status":"queued","data":{}}"""))
    }

    @Test
    fun `failed poll carries the message`() {
        val poll = parsePollResponse("""{"status":"failed","compute_status":"failed","message":"Sorry, try again.","data":{}}""")!!
        assertTrue(poll.isFailed)
        assertEquals("Sorry, try again.", poll.message)
    }

    @Test
    fun `garbage poll body is null`() {
        assertNull(parsePollResponse("<html>502</html>"))
        assertNull(parsePollResponse(null))
    }

    @Test
    fun `pending recommendation round trips`() {
        val pending = PendingRecommendation("abc-123", "FR")
        assertEquals(pending, PendingRecommendation.decode(pending.encode()))
        assertNull(PendingRecommendation.decode("garbage"))
    }
}
