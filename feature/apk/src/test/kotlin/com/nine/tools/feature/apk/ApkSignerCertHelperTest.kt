package com.nine.tools.feature.apk

import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.SecureRandom

class ApkSignerCertHelperTest {

    @Test
    fun `buildSelfSignedRsaCertificate generates valid verifiable X509 v3 cert`() {
        val kpg = KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048, SecureRandom())
        }
        val keyPair = kpg.generateKeyPair()
        val cert = ApkSignerCertHelper.buildSelfSignedRsaCertificate(keyPair)

        cert.verify(keyPair.public)
        assertEqualsVersion3(cert.version)
        assertTrue(cert.subjectX500Principal.name.contains("Nine Tools Local Signer"))
        assertTrue(cert.issuerX500Principal == cert.subjectX500Principal)
    }

    private fun assertEqualsVersion3(version: Int) {
        assertTrue("Expected X.509 v3 certificate, got $version", version == 3)
    }
}
