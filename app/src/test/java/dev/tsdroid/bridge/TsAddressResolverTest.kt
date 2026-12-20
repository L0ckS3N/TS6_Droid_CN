package dev.tsdroid.bridge

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class TsAddressResolverTest {

    private fun encodeDnsName(name: String): ByteArray {
        val out = ByteArrayOutputStream()
        if (name.isNotEmpty() && name != ".") {
            for (label in name.split('.')) {
                out.write(label.length)
                out.write(label.toByteArray(Charsets.US_ASCII))
            }
        }
        out.write(0)
        return out.toByteArray()
    }

    private fun buildSrvDnsResponse(
        qname: String,
        answers: List<ByteArray>,
        rcode: Int = 0,
    ): ByteArray {
        val p = ByteArrayOutputStream()
        // Header: ID=0x1234, Flags=0x8180 | rcode, QD=1, AN=answers.size, NS=0, AR=0
        p.write(
            byteArrayOf(
                0x12,
                0x34,
                0x81.toByte(),
                (0x80 or (rcode and 0x0F)).toByte(),
                0x00,
                0x01,
                ((answers.size shr 8) and 0xFF).toByte(),
                (answers.size and 0xFF).toByte(),
                0x00,
                0x00,
                0x00,
                0x00,
            ),
        )
        // Question: QTYPE=33 (SRV), QCLASS=1 (IN)
        p.write(encodeDnsName(qname))
        p.write(byteArrayOf(0x00, 33, 0x00, 0x01))
        answers.forEach { p.write(it) }
        return p.toByteArray()
    }

    private fun buildSrvAnswer(
        priority: Int,
        weight: Int,
        port: Int,
        target: String,
        rawTargetBytes: ByteArray? = null,
    ): ByteArray {
        val a = ByteArrayOutputStream()
        // Compressed NAME pointer to offset 12, TYPE=33, CLASS=1, TTL=600
        a.write(byteArrayOf(0xC0.toByte(), 0x0C, 0x00, 33, 0x00, 0x01, 0x00, 0x00, 0x02, 0x58))
        val targetBytes = rawTargetBytes ?: encodeDnsName(target)
        val rdLength = 6 + targetBytes.size
        a.write((rdLength shr 8) and 0xFF)
        a.write(rdLength and 0xFF)
        a.write((priority shr 8) and 0xFF)
        a.write(priority and 0xFF)
        a.write((weight shr 8) and 0xFF)
        a.write(weight and 0xFF)
        a.write((port shr 8) and 0xFF)
        a.write(port and 0xFF)
        a.write(targetBytes)
        return a.toByteArray()
    }

    private class FakeBackend(
        private val srvMap: Map<String, List<TsAddressResolver.SrvRecord>> = emptyMap(),
        private val ipMap: Map<String, String> = emptyMap(),
        private val tsdnsMap: Map<Triple<String, Int, String>, String> = emptyMap(),
    ) : TsAddressResolver.ResolverBackend {
        val srvQueries = mutableListOf<String>()
        val ipQueries = mutableListOf<String>()
        val tsdnsQueries = mutableListOf<Triple<String, Int, String>>()

        override suspend fun querySrv(srvName: String): List<TsAddressResolver.SrvRecord> {
            synchronized(srvQueries) { srvQueries.add(srvName) }
            return srvMap[srvName].orEmpty()
        }

        override suspend fun queryHostIp(host: String): String? {
            synchronized(ipQueries) { ipQueries.add(host) }
            return ipMap[host]
        }

        override suspend fun queryTsdns(ip: String, port: Int, queryHost: String): String? {
            val key = Triple(ip, port, queryHost)
            synchronized(tsdnsQueries) { tsdnsQueries.add(key) }
            return tsdnsMap[key]
        }
    }

    @Test
    fun `parses RFC 2782 SRV answer from raw DNS packet`() {
        val packet = buildSrvDnsResponse(
            qname = "_ts3._udp.skyloong.ts3.ren",
            answers = listOf(buildSrvAnswer(5, 0, 3344, "hnb3250.tsdns.vip")),
        )
        val records = TsAddressResolver.parseSrvFromDnsMessage(packet)
        assertEquals(listOf(TsAddressResolver.SrvRecord(5, 0, 3344, "hnb3250.tsdns.vip")), records)
    }

    @Test
    fun `ignores truncated SRV rdata without reading into next answer and rejects pointer loops`() {
        // First answer has rdLength == 6 (empty target bytes); second answer is valid.
        val truncated = buildSrvAnswer(1, 0, 1111, target = "", rawTargetBytes = byteArrayOf())
        val valid = buildSrvAnswer(5, 10, 3344, target = "voice.example.com")
        val packet = buildSrvDnsResponse("_ts3._udp.example.com", listOf(truncated, valid))
        assertEquals(
            listOf(TsAddressResolver.SrvRecord(5, 10, 3344, "voice.example.com")),
            TsAddressResolver.parseSrvFromDnsMessage(packet),
        )

        // Compression pointer pointing into itself (offset 12 is fine, so craft self-loop inside target)
        val loopTarget = byteArrayOf(0xC0.toByte(), 0x35) // jumps out of bounds or loops
        val loopPacket = buildSrvDnsResponse(
            qname = "_ts3._udp.example.com",
            answers = listOf(buildSrvAnswer(1, 0, 9987, target = "", rawTargetBytes = loopTarget)),
        )
        assertTrue(TsAddressResolver.parseSrvFromDnsMessage(loopPacket).isEmpty())

        // NXDOMAIN (rcode = 3) yields empty
        val nxdomain = buildSrvDnsResponse(
            qname = "_ts3._udp.example.com",
            answers = listOf(valid),
            rcode = 3,
        )
        assertTrue(TsAddressResolver.parseSrvFromDnsMessage(nxdomain).isEmpty())
    }

    @Test
    fun `orders SRV records by priority and weighted selection`() {
        val rLowPrio = TsAddressResolver.SrvRecord(20, 100, 9987, "backup.example.com")
        val rZeroWeight = TsAddressResolver.SrvRecord(10, 0, 9988, "zero.example.com")
        val rHighWeight = TsAddressResolver.SrvRecord(10, 100, 9989, "primary.example.com")

        val ordered = TsAddressResolver.orderSrvRecords(
            listOf(rLowPrio, rZeroWeight, rHighWeight),
            random = Random(42),
        )
        assertEquals(listOf(rHighWeight, rZeroWeight, rLowPrio), ordered)
    }

    @Test
    fun `enforces custom port checkbox contract strictly`() {
        // Unchecked: bare domain, IPv4, IPv6 are allowed
        assertEquals(
            TsAddressResolver.AddressValidationResult.Valid("skyloong.ts3.ren"),
            TsAddressResolver.validateAndBuildAddress("skyloong.ts3.ren", useCustomPort = false, rawPort = ""),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.Valid("129.204.36.45"),
            TsAddressResolver.validateAndBuildAddress("129.204.36.45", useCustomPort = false, rawPort = ""),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.Valid("2001:db8::1"),
            TsAddressResolver.validateAndBuildAddress("2001:db8::1", useCustomPort = false, rawPort = ""),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.Valid("2001:db8::1"),
            TsAddressResolver.validateAndBuildAddress("[2001:db8::1]", useCustomPort = false, rawPort = ""),
        )

        // Unchecked: explicit :port MUST be rejected instead of bypassing the checkbox
        assertEquals(
            TsAddressResolver.AddressValidationResult.PortNotAllowedWithoutCustomOption,
            TsAddressResolver.validateAndBuildAddress("skyloong.ts3.ren:3344", useCustomPort = false, rawPort = ""),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.PortNotAllowedWithoutCustomOption,
            TsAddressResolver.validateAndBuildAddress("129.204.36.45:3344", useCustomPort = false, rawPort = ""),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.PortNotAllowedWithoutCustomOption,
            TsAddressResolver.validateAndBuildAddress("[2001:db8::1]:3344", useCustomPort = false, rawPort = ""),
        )

        // Unchecked: malformed ports and broken syntax are rejected cleanly
        assertEquals(
            TsAddressResolver.AddressValidationResult.InvalidPort,
            TsAddressResolver.validateAndBuildAddress("skyloong.ts3.ren:99999", useCustomPort = false, rawPort = ""),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.InvalidPort,
            TsAddressResolver.validateAndBuildAddress("[2001:db8::1]:abc", useCustomPort = false, rawPort = ""),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.InvalidAddress,
            TsAddressResolver.validateAndBuildAddress("[2001:db8::1", useCustomPort = false, rawPort = ""),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.InvalidAddress,
            TsAddressResolver.validateAndBuildAddress("foo:bar:baz", useCustomPort = false, rawPort = ""),
        )

        // Checked: combines host and validated port
        assertEquals(
            TsAddressResolver.AddressValidationResult.Valid("skyloong.ts3.ren:3344"),
            TsAddressResolver.validateAndBuildAddress("skyloong.ts3.ren", useCustomPort = true, rawPort = "3344"),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.Valid("[2001:db8::1]:3344"),
            TsAddressResolver.validateAndBuildAddress("2001:db8::1", useCustomPort = true, rawPort = "3344"),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.InvalidPort,
            TsAddressResolver.validateAndBuildAddress("skyloong.ts3.ren", useCustomPort = true, rawPort = ""),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.InvalidPort,
            TsAddressResolver.validateAndBuildAddress("skyloong.ts3.ren", useCustomPort = true, rawPort = "70000"),
        )
        assertEquals(
            TsAddressResolver.AddressValidationResult.InvalidPort,
            TsAddressResolver.validateAndBuildAddress("[2001:db8::1]:abc", useCustomPort = true, rawPort = "3344"),
        )
    }

    @Test
    fun `parseInput rejects malformed bracketed IPv6 instead of double-wrapping`() {
        assertEquals(TsAddressResolver.ParsedInput.Invalid, TsAddressResolver.parseInput("[2001:db8::1]:abc"))
        assertEquals(TsAddressResolver.ParsedInput.Invalid, TsAddressResolver.parseInput("[2001:db8::1"))
        assertEquals(TsAddressResolver.ParsedInput.Invalid, TsAddressResolver.parseInput("example.com:99999"))
        assertEquals(
            TsAddressResolver.ParsedInput.DirectIp("[2001:db8::1]:3344"),
            TsAddressResolver.parseInput("[2001:db8::1]:3344"),
        )
        assertEquals(
            TsAddressResolver.ParsedInput.DirectIp("[2001:db8::1]:9987"),
            TsAddressResolver.parseInput("2001:db8::1"),
        )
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
    fun `parses TSDNS responses and rejects 404 or malformed ports`() {
        assertEquals("129.204.36.45" to 3344, TsAddressResolver.parseTsdnsResponse("129.204.36.45:3344"))
        assertEquals("129.204.36.45" to 9987, TsAddressResolver.parseTsdnsResponse("129.204.36.45"))
        assertEquals("2001:db8::1" to 3344, TsAddressResolver.parseTsdnsResponse("[2001:db8::1]:3344,1.1.1.1:9987"))
        assertNull(TsAddressResolver.parseTsdnsResponse("404"))
        assertNull(TsAddressResolver.parseTsdnsResponse("NORESPONSE"))
        assertNull(TsAddressResolver.parseTsdnsResponse("129.204.36.45:99999"))
        assertNull(TsAddressResolver.parseTsdnsResponse("[2001:db8::1]:abc"))
        assertNull(TsAddressResolver.parseTsdnsResponse(""))
    }

    @Test
    fun `validates IPv4 and IPv6 literals strictly`() {
        assertTrue(TsAddressResolver.isIpv4Literal("129.204.36.45"))
        assertFalse(TsAddressResolver.isIpv4Literal("skyloong.ts3.ren"))
        assertFalse(TsAddressResolver.isIpv4Literal("999.1.1.1"))
        assertFalse(TsAddressResolver.isIpv4Literal("1.2.3.-1"))

        assertTrue(TsAddressResolver.isIpv6Literal("2001:db8::1"))
        assertTrue(TsAddressResolver.isIpv6Literal("::1"))
        assertTrue(TsAddressResolver.isIpv6Literal("fe80::1%wlan0"))
        assertFalse(TsAddressResolver.isIpv6Literal("foo:bar:baz"))
        assertFalse(TsAddressResolver.isIpv6Literal("2001::db8::1"))
        assertFalse(TsAddressResolver.isIpv6Literal("[2001:db8::1]"))
    }

    @Test
    fun `resolves via _ts3 SRV first and falls back to second target when first has no IP`() = runBlocking {
        val backend = FakeBackend(
            srvMap = mapOf(
                "_ts3._udp.skyloong.ts3.ren" to listOf(
                    TsAddressResolver.SrvRecord(1, 0, 1111, "dead.example.com"),
                    TsAddressResolver.SrvRecord(5, 0, 3344, "hnb3250.tsdns.vip"),
                ),
            ),
            ipMap = mapOf(
                "hnb3250.tsdns.vip" to "129.204.36.45",
                "skyloong.ts3.ren" to "10.0.0.1",
            ),
        )
        val resolved = TsAddressResolver.resolve("skyloong.ts3.ren", backend, Random(0))
        assertEquals("129.204.36.45:3344", resolved)
        assertTrue(backend.tsdnsQueries.isEmpty())
    }

    @Test
    fun `resolves via _tsdns SRV walking parent domains without touching A fallback`() = runBlocking {
        val backend = FakeBackend(
            srvMap = mapOf(
                "_tsdns._tcp.example.com" to listOf(
                    TsAddressResolver.SrvRecord(10, 0, 41144, "tsdns.example.com"),
                ),
            ),
            ipMap = mapOf(
                "tsdns.example.com" to "203.0.113.10",
                "voice.example.com" to "203.0.113.99",
            ),
            tsdnsMap = mapOf(
                Triple("203.0.113.10", 41144, "clan.example.com") to "voice.example.com:10022",
            ),
        )
        val resolved = TsAddressResolver.resolve("clan.example.com", backend, Random(0))
        assertEquals("203.0.113.99:10022", resolved)
    }

    @Test
    fun `normal domain without SRV resolves directly to port 9987 without blind TSDNS TCP probe`() = runBlocking {
        val backend = FakeBackend(
            ipMap = mapOf("voice.myclan.com" to "198.51.100.7"),
        )
        val resolved = TsAddressResolver.resolve("voice.myclan.com", backend, Random(0))
        assertEquals("198.51.100.7:9987", resolved)
        // Must NEVER blindly connect to port 41144 when no _tsdns._tcp SRV record exists
        assertTrue(backend.tsdnsQueries.isEmpty())
    }

    @Test
    fun `explicit host with port skips SRV and TSDNS, and direct IP skips all lookups`() = runBlocking {
        val hostPortBackend = FakeBackend(
            srvMap = mapOf(
                "_ts3._udp.voice.myclan.com" to listOf(TsAddressResolver.SrvRecord(1, 0, 5555, "wrong.example.com")),
            ),
            ipMap = mapOf("voice.myclan.com" to "198.51.100.7"),
        )
        assertEquals("198.51.100.7:3344", TsAddressResolver.resolve("voice.myclan.com:3344", hostPortBackend))
        assertTrue(hostPortBackend.srvQueries.isEmpty())
        assertTrue(hostPortBackend.tsdnsQueries.isEmpty())

        val directIpBackend = FakeBackend()
        assertEquals("129.204.36.45:9987", TsAddressResolver.resolve("129.204.36.45", directIpBackend))
        assertEquals("[2001:db8::1]:3344", TsAddressResolver.resolve("[2001:db8::1]:3344", directIpBackend))
        assertEquals("mytsserver", TsAddressResolver.resolve("mytsserver", directIpBackend))
        assertTrue(directIpBackend.srvQueries.isEmpty())
        assertTrue(directIpBackend.ipQueries.isEmpty())
        assertTrue(directIpBackend.tsdnsQueries.isEmpty())
    }
}
