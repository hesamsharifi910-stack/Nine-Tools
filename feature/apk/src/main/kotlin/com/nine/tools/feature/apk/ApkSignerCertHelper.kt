package com.nine.tools.feature.apk

import com.android.apksig.ApkSigner
import com.android.apksig.util.DataSources
import com.nine.tools.core.common.RamBudget
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec

internal object ApkSignerCertHelper {

    private const val PK8_FILE = "nine_signer_pk8.der"
    private const val X509_FILE = "nine_signer_x509.der"

    fun loadOrCreateSigner(filesDir: File): Pair<PrivateKey, X509Certificate> {
        val pkFile = File(filesDir, PK8_FILE)
        val certFile = File(filesDir, X509_FILE)
        if (pkFile.exists() && certFile.exists()) {
            val loaded = runCatching {
                val pkBytes = pkFile.readBytes()
                val kf = KeyFactory.getInstance("RSA")
                val privateKey = kf.generatePrivate(PKCS8EncodedKeySpec(pkBytes))
                val cf = CertificateFactory.getInstance("X.509")
                val cert = cf.generateCertificate(ByteArrayInputStream(certFile.readBytes())) as X509Certificate
                cert.verify(cert.publicKey)
                privateKey to cert
            }.getOrNull()
            if (loaded != null) return loaded
        }

        val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, SecureRandom()) }
        val keyPair = kpg.generateKeyPair()
        val cert = buildSelfSignedRsaCertificate(keyPair)
        filesDir.mkdirs()
        pkFile.writeBytes(keyPair.private.encoded)
        certFile.writeBytes(cert.encoded)
        return keyPair.private to cert
    }

    fun signApk(inputApk: File, outputApk: File, privateKey: PrivateKey, certificate: X509Certificate) {
        val signerConfig = ApkSigner.SignerConfig.Builder(
            "nine_tools_local",
            privateKey,
            listOf(certificate)
        ).build()
        val builder = ApkSigner.Builder(listOf(signerConfig))
            .setOutputApk(outputApk)
            .setV1SigningEnabled(true)
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(true)
            .setCreatedBy("Nine Tools")

        val len = inputApk.length()
        if (len > 0L && RamBudget.fitsInRamBudget(len, fraction = 0.50, maxBytes = 64L * 1024 * 1024)) {
            val bytes = BufferedInputStream(FileInputStream(inputApk), RamBudget.DEFAULT_IO_BUFFER_BYTES).use {
                it.readBytes()
            }
            builder.setInputApk(DataSources.asDataSource(ByteBuffer.wrap(bytes)))
        } else {
            builder.setInputApk(inputApk)
        }

        builder.build().sign()
    }

    /**
     * Pure-Kotlin ASN.1 DER X.509 v3 self-signed certificate builder signed with SHA256withRSA.
     * Avoids JDK-internal sun.security.x509 classes unavailable on Android runtime.
     */
    internal fun buildSelfSignedRsaCertificate(
        keyPair: KeyPair,
        commonName: String = "Nine Tools Local Signer"
    ): X509Certificate {
        // OID 1.2.840.113549.1.1.11 (sha256WithRSAEncryption) + NULL
        val sha256RsaOid = derTlv(
            0x06,
            byteArrayOf(
                0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B
            )
        )
        val algId = derSequence(sha256RsaOid + derTlv(0x05, byteArrayOf()))

        // version [0] EXPLICIT INTEGER 2 (v3)
        val version = derTlv(0xA0, derInteger(BigInteger.valueOf(2)))

        // serialNumber positive random 63-bit integer
        val serialBytes = ByteArray(8).also { SecureRandom().nextBytes(it) }
        serialBytes[0] = (serialBytes[0].toInt() and 0x7F).toByte()
        if (serialBytes[0].toInt() == 0) serialBytes[0] = 0x01
        val serial = derInteger(BigInteger(1, serialBytes))

        // issuer / subject: SEQUENCE { SET { SEQUENCE { OID 2.5.4.3 (CN), UTF8String } } }
        val cnOid = derTlv(0x06, byteArrayOf(0x55, 0x04, 0x03))
        val cnVal = derTlv(0x0C, commonName.toByteArray(StandardCharsets.UTF_8))
        val name = derSequence(derTlv(0x31, derSequence(cnOid + cnVal)))

        // validity: UTCTime 2025-01-01 to 2049-12-31
        val notBefore = derTlv(0x17, "250101000000Z".toByteArray(StandardCharsets.US_ASCII))
        val notAfter = derTlv(0x17, "491231235959Z".toByteArray(StandardCharsets.US_ASCII))
        val validity = derSequence(notBefore + notAfter)

        // subjectPublicKeyInfo already DER-encoded by Java RSA PublicKey
        val spki = keyPair.public.encoded

        val tbsCertificate = derSequence(version + serial + algId + name + validity + name + spki)

        val sigBytes = Signature.getInstance("SHA256withRSA").run {
            initSign(keyPair.private)
            update(tbsCertificate)
            sign()
        }
        val signatureBitString = derTlv(0x03, byteArrayOf(0x00) + sigBytes)
        val certDer = derSequence(tbsCertificate + algId + signatureBitString)

        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
    }

    private fun derSequence(content: ByteArray): ByteArray = derTlv(0x30, content)

    private fun derInteger(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        return derTlv(0x02, raw)
    }

    private fun derTlv(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(content.size + 6)
        out.write(tag)
        val len = content.size
        when {
            len < 0x80 -> out.write(len)
            len <= 0xFF -> {
                out.write(0x81)
                out.write(len)
            }
            len <= 0xFFFF -> {
                out.write(0x82)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            else -> {
                out.write(0x83)
                out.write((len ushr 16) and 0xFF)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }
}
