package com.qvault.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DomainNormalizerTest {
    @Test
    fun `normalizes subdomains and multi-part TLDs consistently`() {
        assertEquals("google.com", DomainNormalizer.normalize("https://accounts.google.com/signin"))
        assertEquals("github.com", DomainNormalizer.normalize("www.github.com"))
        assertEquals("amazon.co.uk", DomainNormalizer.normalize("https://signin.amazon.co.uk/ap/signin"))
        assertEquals("hdfcbank.co.in", DomainNormalizer.normalize("netbanking.hdfcbank.co.in"))
        assertNull(DomainNormalizer.normalize(""))
    }
}
