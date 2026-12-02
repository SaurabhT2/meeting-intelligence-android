package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PkceTest {
    @Test
    fun challengeMatchesRfc7636S256KnownVector() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.challengeFor(verifier))
    }

    @Test
    fun generatedVerifierMeetsPkceLengthAndAlphabetRequirements() {
        val pair = Pkce.generate()
        assertTrue(pair.verifier.length in 43..128)
        assertTrue(pair.verifier.matches(Regex("^[A-Za-z0-9_-]+$")))
        assertEquals(Pkce.challengeFor(pair.verifier), pair.challenge)
    }

    @Test
    fun challengeDoesNotExposeVerifier() {
        val pair = Pkce.generate()
        assertFalse(pair.challenge.contains(pair.verifier))
        assertEquals(43, pair.challenge.length)
    }

    @Test
    fun challengeIsDeterministicForSameVerifier() {
        val verifier = "a".repeat(64)
        assertEquals(Pkce.challengeFor(verifier), Pkce.challengeFor(verifier))
    }
}