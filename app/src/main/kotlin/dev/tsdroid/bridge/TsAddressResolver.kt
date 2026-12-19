package dev.tsdroid.bridge

import android.net.DnsResolver
import android.os.CancellationSignal
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume

/**
 * Resolves TeamSpeak server addresses using Android's native DNS stack before handing off
 * to Rust tslib.
 *
 * Rust tsclientlib/hickory-resolver reads /etc/resolv.conf, which does not exist on Android,
 * causing SRV and domain lookups to fail (especially where 8.8.8.8 is unreachable).
 *
 * Resolution order (matching official TeamSpeak client):
 * 1. Direct IP / IP:port -> returned immediately.
 * 2. host:port -> resolve host via system DNS -> ip:port.
 * 3. Bare domain -> _ts3._udp.<host> SRV -> TSDNS -> A/AAAA:9987 -> fallback to raw input.
 */
object TsAddressResolver {

    private const val TAG = "TsAddressResolver"
    private const val DEFAULT_TS_PORT = 9987
    private const val TSDNS_DEFAULT_PORT = 41144
    private const val CLASS_IN = 1
    private const val TYPE_SRV = 33
    private const val TYPE_A = 1
    private const val DNS_TIMEOUT_MS = 4_000L
    private const val TSDNS_TIMEOUT_MS = 2_500

    data class SrvRecord(
        val priority: Int,
        val weight: Int,
        val port: Int,
        val target: String,
    )

    internal sealed class ParsedInput {
        data class DirectIp(val formatted: String) : ParsedInput()
        data class HostWithPort(val host: String, val port: Int) : ParsedInput()
        data class BareHost(val host: String) : ParsedInput()
    }

    suspend fun resolve(rawAddress: String): String = withContext(Dispatchers.IO) {
        val trimmed = rawAddress.trim()
        if (trimmed.isEmpty()) return@withContext trimmed

        when (val parsed = parseInput(trimmed)) {
            is ParsedInput.DirectIp -> parsed.formatted

            is ParsedInput.HostWithPort -> {
                val ip = resolveHostToIp(parsed.host)
                if (ip != null) {
                    formatHostPort(ip, parsed.port).also {
                        Log.i(TAG, "Resolved '$trimmed' -> '$it'")
                    }
                } else {
                    trimmed
                }
            }

            is ParsedInput.BareHost -> {
                val host = parsed.host.trimEnd('.')
                if (host.contains('.')) {
                    // 1. TeamSpeak SRV record: _ts3._udp.<host>
                    resolveViaTs3Srv(host)?.let { resolved ->
                        Log.i(TAG, "Resolved '$trimmed' via _ts3._udp SRV -> '$resolved'")
                        return@withContext resolved
                    }

                    // 2. TSDNS (_tsdns._tcp.<domain> SRV or direct port 41144)
                    resolveViaTsdns(host)?.let { resolved ->
                        Log.i(TAG, "Resolved '$trimmed' via TSDNS -> '$resolved'")
                        return@withContext resolved
                    }

                    // 3. Direct A / AAAA record on default TS3 port 9987
                    resolveHostToIp(host)?.let { ip ->
                        val resolved = formatHostPort(ip, DEFAULT_TS_PORT)
                        Log.i(TAG, "Resolved '$trimmed' via A/AAAA -> '$resolved'")
                        return@withContext resolved
                    }
                }

                // 4. Fallback to original input (e.g., TeamSpeak Server Nicknames)
                trimmed
            }
        }
    }

    internal fun parseInput(raw: String): ParsedInput {
        val s = raw.trim()

        // Bracketed IPv6: [::1]:9987 or [::1]
        if (s.startsWith("[")) {
            val closeIdx = s.indexOf(']')
            if (closeIdx > 1) {
                val ipv6 = s.substring(1, closeIdx)
                val rest = s.substring(closeIdx + 1)
                if (rest.startsWith(":")) {
                    val port = rest.substring(1).toIntOrNull()
                    if (port != null && port in 1..65535) {
                        return ParsedInput.DirectIp("[$ipv6]:$port")
                    }
                } else if (rest.isEmpty()) {
                    return ParsedInput.DirectIp("[$ipv6]:$DEFAULT_TS_PORT")
                }
            }
        }

        val firstColon = s.indexOf(':')
        val lastColon = s.lastIndexOf(':')

        // Bare IPv6 without brackets (contains multiple colons)
        if (firstColon != -1 && firstColon != lastColon) {
            return ParsedInput.DirectIp("[$s]:$DEFAULT_TS_PORT")
        }

        // Single colon: host:port
        if (firstColon > 0) {
            val host = s.substring(0, firstColon).trim()
            val port = s.substring(firstColon + 1).trim().toIntOrNull()
            if (host.isNotEmpty() && port != null && port in 1..65535) {
                return if (isIpv4Literal(host)) {
                    ParsedInput.DirectIp("$host:$port")
                } else {
                    ParsedInput.HostWithPort(host, port)
                }
            }
        }

        // Bare IPv4
        if (isIpv4Literal(s)) {
            return ParsedInput.DirectIp("$s:$DEFAULT_TS_PORT")
        }

        return ParsedInput.BareHost(s)
    }

    /**
     * Splits an address string into (host, optionalPort) without inventing a default port.
     * Examples:
     * - "skyloong.ts3.ren" -> ("skyloong.ts3.ren", null)
     * - "129.204.36.45:3344" -> ("129.204.36.45", "3344")
     * - "[2001:db8::1]:3344" -> ("2001:db8::1", "3344")
     */
    fun splitHostAndPort(raw: String): Pair<String, String?> {
        val s = raw.trim()
        if (s.isEmpty()) return "" to null

        if (s.startsWith("[")) {
            val closeIdx = s.indexOf(']')
            if (closeIdx > 1) {
                val ipv6 = s.substring(1, closeIdx)
                val rest = s.substring(closeIdx + 1)
                if (rest.startsWith(":")) {
                    val portNum = rest.substring(1).trim().toIntOrNull()
                    if (portNum != null && portNum in 1..65535) {
                        return ipv6 to portNum.toString()
                    }
                }
                return ipv6 to null
            }
        }

        val firstColon = s.indexOf(':')
        val lastColon = s.lastIndexOf(':')
        if (firstColon != -1 && firstColon != lastColon) {
            // Bare IPv6 without port
            return s to null
        }
        if (firstColon > 0) {
            val host = s.substring(0, firstColon).trim()
            val portNum = s.substring(firstColon + 1).trim().toIntOrNull()
            if (host.isNotEmpty() && portNum != null && portNum in 1..65535) {
                return host to portNum.toString()
            }
        }
        return s to null
    }

    fun combineHostAndPort(rawHost: String, port: String?): String {
        val cleanHost = splitHostAndPort(rawHost).first
        val cleanPort = port?.trim()?.takeIf { it.isNotEmpty() } ?: return cleanHost
        return if (cleanHost.contains(':') && !cleanHost.startsWith("[")) {
            "[$cleanHost]:$cleanPort"
        } else {
            "$cleanHost:$cleanPort"
        }
    }

    internal fun isIpv4Literal(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        for (part in parts) {
            if (part.isEmpty() || part.length > 3 || !part.all { it.isDigit() }) return false
            val value = part.toIntOrNull() ?: return false
            if (value !in 0..255) return false
        }
        return true
    }

    private fun formatHostPort(ip: String, port: Int): String {
        val cleanIp = ip.substringBefore('%')
        return if (cleanIp.contains(':') && !cleanIp.startsWith("[")) {
            "[$cleanIp]:$port"
        } else {
            "$cleanIp:$port"
        }
    }

    private suspend fun resolveViaTs3Srv(host: String): String? {
        val srvName = "_ts3._udp.$host"
        val records = querySrvRecords(srvName)
        if (records.isEmpty()) return null

        val sorted = records.sortedWith(
            compareBy<SrvRecord> { it.priority }.thenByDescending { it.weight }
        )
        for (record in sorted) {
            val target = record.target.trimEnd('.')
            if (target.isEmpty() || record.port !in 1..65535) continue
            val ip = resolveHostToIp(target)
            if (ip != null) {
                return formatHostPort(ip, record.port)
            }
        }
        return null
    }

    private suspend fun resolveViaTsdns(host: String): String? {
        val candidates = mutableListOf<Pair<String, Int>>()

        // Look up _tsdns._tcp.<domain> SRV walking up parent domains
        val labels = host.split('.')
        for (startIdx in 0..maxOf(0, labels.size - 2)) {
            val domain = labels.subList(startIdx, labels.size).joinToString(".")
            val srvRecords = querySrvRecords("_tsdns._tcp.$domain")
            if (srvRecords.isNotEmpty()) {
                srvRecords
                    .sortedWith(compareBy<SrvRecord> { it.priority }.thenByDescending { it.weight })
                    .forEach { rec ->
                        val target = rec.target.trimEnd('.')
                        if (target.isNotEmpty() && rec.port in 1..65535) {
                            candidates.add(target to rec.port)
                        }
                    }
                break
            }
        }

        // Also try direct TSDNS on the target host's port 41144 if no SRV found
        if (candidates.isEmpty()) {
            candidates.add(host to TSDNS_DEFAULT_PORT)
        }

        for ((tsdnsHost, tsdnsPort) in candidates) {
            val tsdnsIp = resolveHostToIp(tsdnsHost) ?: continue
            val response = queryTsdnsServer(tsdnsIp, tsdnsPort, host) ?: continue
            val parsed = parseTsdnsResponse(response) ?: continue
            val resolvedIp = resolveHostToIp(parsed.first) ?: continue
            return formatHostPort(resolvedIp, parsed.second)
        }

        return null
    }

    private fun queryTsdnsServer(ip: String, port: Int, queryHost: String): String? {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), TSDNS_TIMEOUT_MS)
                socket.soTimeout = TSDNS_TIMEOUT_MS
                val out = socket.getOutputStream()
                out.write("$queryHost\r\n".toByteArray(Charsets.UTF_8))
                out.flush()
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                val line = reader.readLine()?.trim()
                if (line.isNullOrEmpty() || line.startsWith("404")) null else line
            }
        } catch (e: Exception) {
            Log.d(TAG, "TSDNS query to $ip:$port for '$queryHost' failed: ${e.message}")
            null
        }
    }

    internal fun parseTsdnsResponse(response: String): Pair<String, Int>? {
        val firstEntry = response.split(',').firstOrNull()?.trim() ?: return null
        if (firstEntry.isEmpty() || firstEntry.startsWith("404")) return null
        return when (val parsed = parseInput(firstEntry)) {
            is ParsedInput.DirectIp -> {
                val lastColon = parsed.formatted.lastIndexOf(':')
                val hostPart = parsed.formatted.substring(0, lastColon).removeSurrounding("[", "]")
                val portPart = parsed.formatted.substring(lastColon + 1).toIntOrNull() ?: return null
                hostPart to portPart
            }
            is ParsedInput.HostWithPort -> parsed.host to parsed.port
            is ParsedInput.BareHost -> parsed.host to DEFAULT_TS_PORT
        }
    }

    private suspend fun querySrvRecords(srvName: String): List<SrvRecord> {
        // Primary: Android system DnsResolver.rawQuery (API 29+)
        val systemRecords = querySrvViaAndroidDnsResolver(srvName)
        if (systemRecords.isNotEmpty()) {
            return systemRecords
        }

        // Secondary fallback: Aliyun Public DoH JSON (works in China and globally)
        return querySrvViaAliyunDoH(srvName)
    }

    private suspend fun querySrvViaAndroidDnsResolver(srvName: String): List<SrvRecord> {
        return withTimeoutOrNull(DNS_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val cancelSignal = CancellationSignal()
                cont.invokeOnCancellation { cancelSignal.cancel() }

                try {
                    DnsResolver.getInstance().rawQuery(
                        null,
                        srvName,
                        DnsResolver.CLASS_IN,
                        TYPE_SRV,
                        DnsResolver.FLAG_EMPTY,
                        Dispatchers.IO.asExecutor(),
                        cancelSignal,
                        object : DnsResolver.Callback<ByteArray> {
                            override fun onAnswer(answer: ByteArray, rcode: Int) {
                                if (!cont.isActive) return
                                val parsed = if (rcode == 0) {
                                    parseSrvFromDnsMessage(answer)
                                } else {
                                    emptyList()
                                }
                                cont.resume(parsed)
                            }

                            override fun onError(error: DnsResolver.DnsException) {
                                Log.d(TAG, "Android DnsResolver SRV error for '$srvName': ${error.message}")
                                if (cont.isActive) cont.resume(emptyList())
                            }
                        }
                    )
                } catch (e: Throwable) {
                    Log.w(TAG, "Android DnsResolver SRV call failed for '$srvName'", e)
                    if (cont.isActive) cont.resume(emptyList())
                }
            }
        } ?: emptyList()
    }

    private fun querySrvViaAliyunDoH(srvName: String): List<SrvRecord> {
        return try {
            val encoded = URLEncoder.encode(srvName, "UTF-8")
            val url = URL("https://dns.alidns.com/resolve?name=$encoded&type=SRV")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = DNS_TIMEOUT_MS.toInt()
                readTimeout = DNS_TIMEOUT_MS.toInt()
                requestMethod = "GET"
                setRequestProperty("Accept", "application/dns-json")
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return emptyList()
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseSrvFromDoHJson(body)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Log.d(TAG, "Aliyun DoH SRV fallback failed for '$srvName': ${e.message}")
            emptyList()
        }
    }

    private fun resolveHostToIp(host: String): String? {
        val clean = host.trim().trimEnd('.')
        if (clean.isEmpty()) return null
        if (isIpv4Literal(clean)) return clean
        if (clean.contains(':')) return clean.removeSurrounding("[", "]")

        // Primary: Android system DNS (uses active Wi-Fi/5G/VPN resolver)
        try {
            val addresses = InetAddress.getAllByName(clean)
            val preferred = addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull()
            preferred?.hostAddress?.takeIf { it.isNotBlank() }?.let { return it }
        } catch (e: Exception) {
            Log.d(TAG, "InetAddress lookup failed for '$clean': ${e.message}")
        }

        // Secondary fallback: Aliyun DoH A record
        return queryIpv4ViaAliyunDoH(clean)
    }

    private fun queryIpv4ViaAliyunDoH(host: String): String? {
        return try {
            val encoded = URLEncoder.encode(host, "UTF-8")
            val url = URL("https://dns.alidns.com/resolve?name=$encoded&type=A")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = DNS_TIMEOUT_MS.toInt()
                readTimeout = DNS_TIMEOUT_MS.toInt()
                requestMethod = "GET"
                setRequestProperty("Accept", "application/dns-json")
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(body)
                if (json.optInt("Status", -1) != 0) return null
                val answers = json.optJSONArray("Answer") ?: return null
                for (i in 0 until answers.length()) {
                    val ans = answers.optJSONObject(i) ?: continue
                    if (ans.optInt("type", -1) == TYPE_A) {
                        val data = ans.optString("data", "").trim()
                        if (isIpv4Literal(data)) return data
                    }
                }
                null
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Log.d(TAG, "Aliyun DoH A lookup failed for '$host': ${e.message}")
            null
        }
    }

    internal fun parseSrvFromDoHJson(jsonText: String): List<SrvRecord> {
        return try {
            val json = JSONObject(jsonText)
            if (json.optInt("Status", -1) != 0) return emptyList()
            val answers = json.optJSONArray("Answer") ?: return emptyList()
            val result = mutableListOf<SrvRecord>()
            for (i in 0 until answers.length()) {
                val ans = answers.optJSONObject(i) ?: continue
                if (ans.optInt("type", -1) != TYPE_SRV) continue
                val parts = ans.optString("data", "").trim().split(Regex("\\s+"))
                if (parts.size < 4) continue
                val priority = parts[0].toIntOrNull() ?: continue
                val weight = parts[1].toIntOrNull() ?: continue
                val port = parts[2].toIntOrNull() ?: continue
                val target = parts[3].trimEnd('.')
                if (port in 1..65535 && target.isNotEmpty() && target != ".") {
                    result.add(SrvRecord(priority, weight, port, target))
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Parses RFC 1035 / RFC 2782 DNS wire-format response packets for SRV answer records.
     */
    internal fun parseSrvFromDnsMessage(msg: ByteArray): List<SrvRecord> {
        if (msg.size < 12) return emptyList()
        val rcode = msg[3].toInt() and 0x0F
        if (rcode != 0) return emptyList()

        val qdCount = readUint16(msg, 4)
        val anCount = readUint16(msg, 6)
        if (anCount == 0) return emptyList()

        var offset = 12
        // Skip Question section
        repeat(qdCount) {
            val next = skipDnsName(msg, offset)
            if (next < 0 || next + 4 > msg.size) return emptyList()
            offset = next + 4 // QTYPE (2) + QCLASS (2)
        }

        val records = mutableListOf<SrvRecord>()
        repeat(anCount) {
            val afterName = skipDnsName(msg, offset)
            if (afterName < 0 || afterName + 10 > msg.size) return records
            val type = readUint16(msg, afterName)
            val rrClass = readUint16(msg, afterName + 2)
            val rdLength = readUint16(msg, afterName + 8)
            val rdataStart = afterName + 10
            val rdataEnd = rdataStart + rdLength
            if (rdataEnd > msg.size) return records

            if (type == TYPE_SRV && rrClass == CLASS_IN && rdLength >= 6) {
                val priority = readUint16(msg, rdataStart)
                val weight = readUint16(msg, rdataStart + 2)
                val port = readUint16(msg, rdataStart + 4)
                val target = readDnsName(msg, rdataStart + 6)?.trimEnd('.')
                if (port in 1..65535 && !target.isNullOrEmpty() && target != ".") {
                    records.add(SrvRecord(priority, weight, port, target))
                }
            }
            offset = rdataEnd
        }

        return records
    }

    private fun readUint16(buf: ByteArray, offset: Int): Int {
        return ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
    }

    private fun skipDnsName(msg: ByteArray, start: Int): Int {
        var pos = start
        while (pos < msg.size) {
            val len = msg[pos].toInt() and 0xFF
            when {
                len == 0 -> return pos + 1
                (len and 0xC0) == 0xC0 -> return if (pos + 1 < msg.size) pos + 2 else -1
                (len and 0xC0) != 0 -> return -1
                else -> pos += 1 + len
            }
        }
        return -1
    }

    private fun readDnsName(msg: ByteArray, start: Int): String? {
        val labels = mutableListOf<String>()
        var pos = start
        var jumps = 0
        while (pos < msg.size) {
            val len = msg[pos].toInt() and 0xFF
            when {
                len == 0 -> return labels.joinToString(".")
                (len and 0xC0) == 0xC0 -> {
                    if (pos + 1 >= msg.size || ++jumps > 16) return null
                    val ptr = ((len and 0x3F) shl 8) or (msg[pos + 1].toInt() and 0xFF)
                    if (ptr >= msg.size) return null
                    pos = ptr
                }
                (len and 0xC0) != 0 -> return null
                else -> {
                    if (pos + 1 + len > msg.size) return null
                    labels.add(String(msg, pos + 1, len, Charsets.US_ASCII))
                    pos += 1 + len
                }
            }
        }
        return null
    }
}
