package dev.tsdroid.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class TsAddressResolverTest {

    private fun encodeDnsName(name: String): ByteArray {
        val out = ByteArrayOutputStream()
        for (label in name.split('.')) {
            out.write(label.length)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0)
        return out.toByteArray()
    }

    private fun buildSrvDnsResponse(
        qname: String,
        priority: Int,
        weight: Int,
        port: Int,
        target: String,
    ): ByteArray {
        val p = ByteArrayOutputStream()
        // Header: ID=0x1234, Flags=0x8180 (response, NOERROR), QD=1, AN=1, NS=0, AR=0
        p.write(byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00))
        // Question: QTYPE=33 (SRV), QCLASS=1 (IN)
        p.write(encodeDnsName(qname))
        p.write(byteArrayOf(0x00, 33, 0x00, 0x01))
        // Answer: compressed NAME pointer to offset 12, TYPE=33, CLASS=1, TTL=600
        p.write(byteArrayOf(0xC0.toByte(), 0x0C, 0x00, 33, 0x00, 0x01, 0x00, 0x00, 0x02, 0x58))
        val targetBytes = encodeDnsName(target)
        val rdLength = 6 + targetBytes.size
        p.write((rdLength shr 8) and 0xFF)
        p.write(rdLength and 0xFF)
        p.write((priority shr 8) and 0xFF)
        p.write(priority and 0xFF)
        p.write((weight shr 8) and 0xFF)
        p.write(weight and 0xFF)
        p.write((port shr 8) and 0xFF)
        p.write(port and 0xFF)
        p.write(targetBytes)
        return p.toByteArray()
    }

    @Test
    fun `parses RFC 2782 SRV answer from raw DNS packet`() {
        val packet = buildSrvDnsResponse(
            qname = "_ts3._udp.skyloong.ts3.ren",
            priority = 5,
            weight = 0,
            port = 3344,
            target = "hnb3250.tsdns.vip",
        )
        val records = TsAddressResolver.parseSrvFromDnsMessage(packet)
        assertEquals(1, records.size)
        assertEquals(TsAddressResolver.SrvRecord(5, 0, 3344, "hnb3250.tsdns.vip"), records[0])
    }

    @Test
    fun `splits and combines host and optional port`() {
        assertEquals("skyloong.ts3.ren" to null, TsAddressResolver.splitHostAndPort("skyloong.ts3.ren"))
        assertEquals("129.204.36.45" to "3344", TsAddressResolver.splitHostAndPort("129.204.36.45:3344"))
        assertEquals("2001:db8::1" to "3344", TsAddressResolver.splitHostAndPort("[2001:db8::1]:3344"))
        assertEquals("2001:db8::1" to null, TsAddressResolver.splitHostAndPort("2001:db8::1"))

        assertEquals("129.204.36.45:3344", TsAddressResolver.combineHostAndPort("129.204.36.45", "3344"))
        assertEquals("129.204.36.45:3344", TsAddressResolver.combineHostAndPort("129.204.36.45:9987", "3344"))
        assertEquals("[2001:db8::1]:3344", TsAddressResolver.combineHostAndPort("2001:db8::1", "3344"))
        assertEquals("skyloong.ts3.ren", TsAddressResolver.combineHostAndPort("skyloong.ts3.ren", ""))
    }

    @Test
    fun `parses TSDNS responses and rejects 404`() {
        assertEquals("129.204.36.45" to 3344, TsAddressResolver.parseTsdnsResponse("129.204.36.45:3344"))
        assertEquals("129.204.36.45" to 9987, TsAddressResolver.parseTsdnsResponse("129.204.36.45"))
        assertNull(TsAddressResolver.parseTsdnsResponse("404"))
        assertNull(TsAddressResolver.parseTsdnsResponse(""))
    }

    @Test
    fun `validates IPv4 literals strictly`() {
        assertTrue(TsAddressResolver.isIpv4Literal("129.204.36.45"))
        assertFalse(TsAddressResolver.isIpv4Literal("skyloong.ts3.ren"))
        assertFalse(TsAddressResolver.isIpv4Literal("999.1.1.1"))
        assertFalse(TsAddressResolver.isIpv4Literal("1.2.3.-1"))
    }
}
