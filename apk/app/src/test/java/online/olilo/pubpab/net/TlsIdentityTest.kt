package online.olilo.pubpab.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Date

class TlsIdentityTest {
    @Test
    fun selfSignedCertificateParsesAndVerifies() {
        val now = 1_800_000_000_000L // 2027-01-15
        val id = TlsIdentity.generate(now)
        val cert = id.certificate
        assertEquals(3, cert.version)
        assertEquals("CN=PubPab", cert.subjectX500Principal.name)
        assertEquals(cert.subjectX500Principal, cert.issuerX500Principal)
        assertEquals("SHA256withECDSA", cert.sigAlgName)
        assertEquals("EC", cert.publicKey.algorithm)
        assertTrue(cert.serialNumber.signum() > 0)
        assertEquals(now - 24L * 60 * 60 * 1000, cert.notBefore.time)
        assertEquals(now + 3650L * 24 * 60 * 60 * 1000, cert.notAfter.time)
        cert.checkValidity(Date(now))
        cert.verify(cert.publicKey) // เซ็นด้วยกุญแจของตัวเองจริง

        // อ่าน DER กลับมาแล้วได้ใบเดิม (encoding ถูกต้องตามมาตรฐาน)
        val again = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(cert.encoded)) as X509Certificate
        assertArrayEquals(cert.encoded, again.encoded)
    }

    @Test
    fun fingerprintIsBase64UrlSha256OfDer() {
        val id = TlsIdentity.generate()
        val expected = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(id.certificate.encoded))
        assertEquals(expected, id.fingerprint)
        assertEquals(id.fingerprint, id.fingerprint) // คงที่
        assertTrue(Regex("^[A-Za-z0-9_-]{43}$").matches(id.fingerprint))
        assertNotEquals(id.fingerprint, TlsIdentity.generate().fingerprint) // กุญแจใหม่ทุกครั้ง
    }

    @Test
    fun timesAfter2049UseGeneralizedTime() {
        val utc = Der.time(Date(2_000_000_000_000L)) // 2033
        assertEquals(0x17, utc[0].toInt())
        assertEquals("330518033320Z", String(utc, 2, utc.size - 2, Charsets.US_ASCII))
        val generalized = Der.time(Date(2_600_000_000_000L)) // 2052
        assertEquals(0x18, generalized[0].toInt())
        assertEquals("20520522141320Z", String(generalized, 2, generalized.size - 2, Charsets.US_ASCII))
    }

    @Test
    fun oidEncoding() {
        // 1.2.840.10045.4.3.2 = ecdsa-with-SHA256
        assertArrayEquals(
            byteArrayOf(0x06, 0x08, 0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x04, 0x03, 0x02),
            Der.oid("1.2.840.10045.4.3.2"),
        )
    }
}
