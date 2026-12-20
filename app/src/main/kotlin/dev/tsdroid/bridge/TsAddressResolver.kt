package dev.tsdroid.bridge

import android.net.DnsResolver
import android.os.CancellationSignal
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.resume
import kotlin.random.Random

/**
 * Resolves TeamSpeak server addresses using Android's native [DnsResolver] stack before handing
 * off to Rust `tslib`.
 *
 * Rust `tsclientlib` / `hickory-resolver` reads `/etc/resolv.conf`, which does not exist on
 * Android, causing SRV and domain lookups to fail. This resolver stays strictly on Android's
 * system DNS stack (respecting active Wi-Fi / cellular / VPN / Private DNS without leaking
 * hostnames to any hardcoded third-party DNS provider).
 *
 * Resolution order (matching TeamSpeak 3.1+ specification):
 * 1. Direct IP / IP:port -> returned immediately.
 * 2. `host:port` -> resolve `host` via system DNS -> `ip:port` (skips SRV & TSDNS).
 * 3. Bare domain -> `_ts3._udp.<host>` SRV -> `_tsdns._tcp.<domain>` SRV + TSDNS -> A/AAAA:9987
 *    (all DNS lookups run concurrently; no blind TCP probe to port 41144 when no `_tsdns._tcp`
 *    SRV record exists) -> fallback to raw input (e.g. Server Nicknames).
 */
object TsAddressResolver {

    private const val TAG = "TsAddressResolver"
    private const val DEFAULT_TS_PORT = 9987
    private const val CLASS_IN = 1
    private const val TYPE_SRV = 33
    private const val DNS_TIMEOUT_MS = 4_000L
    private const val TSDNS_TOTAL_TIMEOUT_MS = 2_500L
    private const val TSDNS_CONNECT_TIMEOUT_MS = 1_500
    private const val TSDNS_READ_TIMEOUT_MS = 1_500

    data class SrvRecord(
        val priority: Int,
        val weight: Int,
        val port: Int,
        val target: String,
    )

    sealed class AddressValidationResult {
        data class Valid(val address: String) : AddressValidationResult()
        data object EmptyHost : AddressValidationResult()
        data object PortNotAllowedWithoutCustomOption : AddressValidationResult()
        data object InvalidPort : AddressValidationResult()
        data object InvalidAddress : AddressValidationResult()
    }

    internal sealed class ParsedInput {
        data class DirectIp(val formatted: String) : ParsedInput()
        data class HostWithPort(val host: String, val port: Int) : ParsedInput()
        data class BareHost(val host: String) : ParsedInput()
        data object Invalid : ParsedInput()
    }

    private sealed class InspectedAddress {
        data class Parsed(
            val host: String,
            val explicitPort: Int?,
            val isIpLiteral: Boolean,
        ) : InspectedAddress()

        data object Empty : InspectedAddress()
        data object MalformedPort : InspectedAddress()
        data object InvalidSyntax : InspectedAddress()
    }

    internal interface ResolverBackend {
        suspend fun querySrv(srvName: String): List<SrvRecord>
        suspend fun queryHostIp(host: String): String?
        suspend fun queryTsdns(ip: String, port: Int, queryHost: String): String?
    }

    private object AndroidResolverBackend : ResolverBackend {
        override suspend fun querySrv(srvName: String): List<SrvRecord> =
            querySrvViaAndroidDnsResolver(srvName)

        override suspend fun queryHostIp(host: String): String? =
            queryHostIpViaAndroidDnsResolver(host)

        override suspend fun queryTsdns(ip: String, port: Int, queryHost: String): String? =
            queryTsdnsServer(ip, port, queryHost)
    }

    suspend fun resolve(rawAddress: String): String = resolve(rawAddress, AndroidResolverBackend)

    internal suspend fun resolve(
        rawAddress: String,
        backend: ResolverBackend,
        random: Random = Random.Default,
    ): String = withContext(Dispatchers.IO) {
        val trimmed = rawAddress.trim()
        if (trimmed.isEmpty()) return@withContext trimmed

        when (val parsed = parseInput(trimmed)) {
            is ParsedInput.Invalid -> trimmed
            is ParsedInput.DirectIp -> parsed.formatted

            is ParsedInput.HostWithPort -> {
                val ip = resolveHostToIp(parsed.host, backend)
                if (ip != null) {
                    formatHostPort(ip, parsed.port).also {
                        logInfo("Resolved '$trimmed' -> '$it'")
                    }
                } else {
                    trimmed
                }
            }

            is ParsedInput.BareHost -> {
                val host = parsed.host.trimEnd('.')
                if (!host.contains('.')) {
                    // Single-label host / TeamSpeak Server Nickname
                    return@withContext trimmed
                }

                coroutineScope {
                    val ts3SrvDeferred = async { backend.querySrv("_ts3._udp.$host") }
                    val tsdnsSrvDeferred = async { resolveTsdnsSrvCandidates(host, backend, random) }
                    val directIpDeferred = async { resolveHostToIp(host, backend) }

                    // 1. TeamSpeak SRV record: _ts3._udp.<host>
                    val ts3Records = ts3SrvDeferred.await()
                    if (ts3Records.isNotEmpty()) {
                        for (record in orderSrvRecords(ts3Records, random)) {
                            val target = record.target.trimEnd('.')
                            if (target.isEmpty() || record.port !in 1..65535) continue
                            val ip = resolveHostToIp(target, backend)
                            if (ip != null) {
                                tsdnsSrvDeferred.cancel()
                                directIpDeferred.cancel()
                                val resolved = formatHostPort(ip, record.port)
                                logInfo("Resolved '$trimmed' via _ts3._udp SRV -> '$resolved'")
                                return@coroutineScope resolved
                            }
                        }
                    }

                    // 2. TSDNS via _tsdns._tcp.<domain> SRV only (TeamSpeak 3.1+ spec)
                    val tsdnsCandidates = tsdnsSrvDeferred.await()
                    for ((tsdnsHost, tsdnsPort) in tsdnsCandidates) {
                        val tsdnsIp = resolveHostToIp(tsdnsHost, backend) ?: continue
                        val response = backend.queryTsdns(tsdnsIp, tsdnsPort, host) ?: continue
                        val parsedTsdns = parseTsdnsResponse(response) ?: continue
                        val resolvedIp = resolveHostToIp(parsedTsdns.first, backend) ?: continue
                        directIpDeferred.cancel()
                        val resolved = formatHostPort(resolvedIp, parsedTsdns.second)
                        logInfo("Resolved '$trimmed' via TSDNS -> '$resolved'")
                        return@coroutineScope resolved
                    }

                    // 3. Direct A / AAAA record on default TS3 port 9987
                    directIpDeferred.await()?.let { ip ->
                        val resolved = formatHostPort(ip, DEFAULT_TS_PORT)
                        logInfo("Resolved '$trimmed' via A/AAAA -> '$resolved'")
                        return@coroutineScope resolved
                    }

                    // 4. Fallback to original input
                    trimmed
                }
            }
        }
    }

    /**
     * Validates user form input against the "Specify port (optional)" checkbox contract:
     * - Unchecked (`useCustomPort == false`): explicit `:port` in the address field is rejected
     *   so direct port connections cannot bypass the checkbox; bare hosts / IPs pass through for
     *   automatic SRV / TSDNS / default-port resolution.
     * - Checked (`useCustomPort == true`): requires a valid port (1–65535) and combines it with
     *   the host for direct connection.
     */
    fun validateAndBuildAddress(
        rawAddress: String,
        useCustomPort: Boolean,
        rawPort: String,
    ): AddressValidationResult {
        return when (val inspected = inspectAddressSyntax(rawAddress)) {
            InspectedAddress.Empty -> AddressValidationResult.EmptyHost
            InspectedAddress.MalformedPort -> AddressValidationResult.InvalidPort
            InspectedAddress.InvalidSyntax -> AddressValidationResult.InvalidAddress
            is InspectedAddress.Parsed -> {
                if (!useCustomPort) {
                    if (inspected.explicitPort != null) {
                        AddressValidationResult.PortNotAllowedWithoutCustomOption
                    } else {
                        AddressValidationResult.Valid(inspected.host)
                    }
                } else {
                    val portNum = rawPort.trim().toIntOrNull()
                    if (portNum == null || portNum !in 1..65535) {
                        AddressValidationResult.InvalidPort
                    } else {
                        AddressValidationResult.Valid(formatHostPort(inspected.host, portNum))
                    }
                }
            }
        }
    }

    internal fun parseInput(raw: String): ParsedInput {
        return when (val inspected = inspectAddressSyntax(raw)) {
            InspectedAddress.Empty,
            InspectedAddress.MalformedPort,
            InspectedAddress.InvalidSyntax -> ParsedInput.Invalid

            is InspectedAddress.Parsed -> {
                when {
                    inspected.isIpLiteral -> {
                        val port = inspected.explicitPort ?: DEFAULT_TS_PORT
                        ParsedInput.DirectIp(formatHostPort(inspected.host, port))
                    }
                    inspected.explicitPort != null -> {
                        ParsedInput.HostWithPort(inspected.host, inspected.explicitPort)
                    }
                    else -> ParsedInput.BareHost(inspected.host)
                }
            }
        }
    }

    private fun inspectAddressSyntax(raw: String): InspectedAddress {
        val s = raw.trim()
        if (s.isEmpty()) return InspectedAddress.Empty
        if (s.any { it.isWhitespace() }) return InspectedAddress.InvalidSyntax

        // Bracketed IPv6: [2001:db8::1] or [2001:db8::1]:9987
        if (s.startsWith("[") || s.contains('[') || s.contains(']')) {
            if (!s.startsWith("[")) return InspectedAddress.InvalidSyntax
            val closeIdx = s.indexOf(']')
            if (closeIdx <= 1) return InspectedAddress.InvalidSyntax
            val inner = s.substring(1, closeIdx)
            if (!isIpv6Literal(inner)) return InspectedAddress.InvalidSyntax
            val rest = s.substring(closeIdx + 1)
            return when {
                rest.isEmpty() -> InspectedAddress.Parsed(
                    host = inner,
                    explicitPort = null,
                    isIpLiteral = true,
                )
                rest.startsWith(":") -> {
                    val portStr = rest.substring(1)
                    val port = portStr.toIntOrNull()
                    if (port != null && port in 1..65535 && portStr.all { it.isDigit() }) {
                        InspectedAddress.Parsed(
                            host = inner,
                            explicitPort = port,
                            isIpLiteral = true,
                        )
                    } else {
                        InspectedAddress.MalformedPort
                    }
                }
                else -> InspectedAddress.InvalidSyntax
            }
        }

        val firstColon = s.indexOf(':')
        val lastColon = s.lastIndexOf(':')

        // Multiple colons: must be a bare IPv6 literal without port
        if (firstColon != -1 && firstColon != lastColon) {
            return if (isIpv6Literal(s)) {
                InspectedAddress.Parsed(
                    host = s,
                    explicitPort = null,
                    isIpLiteral = true,
                )
            } else {
                InspectedAddress.InvalidSyntax
            }
        }

        // Single colon: host:port
        if (firstColon >= 0) {
            if (firstColon == 0) return InspectedAddress.InvalidSyntax
            val host = s.substring(0, firstColon)
            val portStr = s.substring(firstColon + 1)
            val port = portStr.toIntOrNull()
            return if (port != null && port in 1..65535 && portStr.all { it.isDigit() }) {
                InspectedAddress.Parsed(
                    host = host,
                    explicitPort = port,
                    isIpLiteral = isIpv4Literal(host),
                )
            } else {
                InspectedAddress.MalformedPort
            }
        }

        return InspectedAddress.Parsed(
            host = s,
            explicitPort = null,
            isIpLiteral = isIpv4Literal(s),
        )
    }

    /**
     * Splits an address string into `(host, optionalPort)` without inventing a default port.
     * Examples:
     * - `"skyloong.ts3.ren"` -> `("skyloong.ts3.ren", null)`
     * - `"129.204.36.45:3344"` -> `("129.204.36.45", "3344")`
     * - `"[2001:db8::1]:3344"` -> `("2001:db8::1", "3344")`
     */
    fun splitHostAndPort(raw: String): Pair<String, String?> {
        val s = raw.trim()
        if (s.isEmpty()) return "" to null
        return when (val inspected = inspectAddressSyntax(s)) {
            is InspectedAddress.Parsed -> inspected.host to inspected.explicitPort?.toString()
            else -> s to null
        }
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

    internal fun isIpv6Literal(host: String): Boolean {
        if (host.isEmpty() || host.contains('[' ) || host.contains(']')) return false
        val zoneIdx = host.indexOf('%')
        val body = if (zoneIdx >= 0) {
            val zone = host.substring(zoneIdx + 1)
            if (zone.isEmpty() || zone.any { it.isWhitespace() }) return false
            host.substring(0, zoneIdx)
        } else {
            host
        }
        if (body.count { it == ':' } < 2) return false
        if (body.contains(":::")) return false
        // At most one "::" zero-compression sequence in a valid IPv6 literal
        val firstDouble = body.indexOf("::")
        if (firstDouble != -1 && body.indexOf("::", firstDouble + 2) != -1) return false
        return body.all { ch ->
            ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F' || ch == ':' || ch == '.'
        }
    }

    private fun formatHostPort(hostOrIp: String, port: Int): String {
        val clean = hostOrIp.substringBefore('%').removeSurrounding("[", "]")
        return if (clean.contains(':')) {
            "[$clean]:$port"
        } else {
            "$clean:$port"
        }
    }

    internal fun tsdnsDomainCandidates(host: String): List<String> {
        val labels = host.trim().trimEnd('.').split('.').filter { it.isNotEmpty() }
        if (labels.size < 2) return emptyList()
        return (0..labels.size - 2).map { startIdx ->
            labels.subList(startIdx, labels.size).joinToString(".")
        }
    }

    /**
     * Orders SRV records per RFC 2782: ascending priority, and weighted random selection within
     * each equal-priority group (weight 0 records still remain selectable after weighted ones).
     */
    internal fun orderSrvRecords(
        records: List<SrvRecord>,
        random: Random = Random.Default,
    ): List<SrvRecord> {
        if (records.size <= 1) return records
        val result = ArrayList<SrvRecord>(records.size)
        val grouped = records.groupBy { it.priority }.toSortedMap()
        for ((_, group) in grouped) {
            if (group.size == 1) {
                result.add(group[0])
                continue
            }
            val remaining = group.toMutableList()
            while (remaining.isNotEmpty()) {
                val totalWeight = remaining.sumOf { it.weight.coerceAtLeast(0) }
                val pickedIdx = if (totalWeight <= 0) {
                    0
                } else {
                    val threshold = random.nextInt(totalWeight) + 1
                    var running = 0
                    var chosen = remaining.lastIndex
                    for (i in remaining.indices) {
                        val w = remaining[i].weight.coerceAtLeast(0)
                        if (w == 0) continue
                        running += w
                        if (running >= threshold) {
                            chosen = i
                            break
                        }
                    }
                    chosen
                }
                result.add(remaining.removeAt(pickedIdx))
            }
        }
        return result
    }

    private suspend fun resolveTsdnsSrvCandidates(
        host: String,
        backend: ResolverBackend,
        random: Random,
    ): List<Pair<String, Int>> {
        val domains = tsdnsDomainCandidates(host)
        if (domains.isEmpty()) return emptyList()
        val results = coroutineScope {
            domains.map { domain ->
                async { backend.querySrv("_tsdns._tcp.$domain") }
            }.awaitAll()
        }
        val matching = results.firstOrNull { it.isNotEmpty() } ?: return emptyList()
        return orderSrvRecords(matching, random).mapNotNull { rec ->
            val target = rec.target.trimEnd('.')
            if (target.isNotEmpty() && rec.port in 1..65535) target to rec.port else null
        }
    }

    private suspend fun resolveHostToIp(host: String, backend: ResolverBackend): String? {
        val clean = host.trim().trimEnd('.').removeSurrounding("[", "]")
        if (clean.isEmpty()) return null
        if (isIpv4Literal(clean)) return clean
        if (isIpv6Literal(clean)) return clean
        return backend.queryHostIp(clean)
    }

    private suspend fun queryTsdnsServer(ip: String, port: Int, queryHost: String): String? {
        return withTimeoutOrNull(TSDNS_TOTAL_TIMEOUT_MS) {
            val socket = Socket()
            val handle = currentCoroutineContext().job.invokeOnCompletion { cause ->
                if (cause != null) runCatching { socket.close() }
            }
            try {
                socket.use { s ->
                    s.connect(InetSocketAddress(ip, port), TSDNS_CONNECT_TIMEOUT_MS)
                    s.soTimeout = TSDNS_READ_TIMEOUT_MS
                    val out = s.getOutputStream()
                    out.write("$queryHost\r\n".toByteArray(Charsets.UTF_8))
                    out.flush()
                    val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                    val line = reader.readLine()?.trim()
                    if (line.isNullOrEmpty() || line.startsWith("404")) null else line
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "TSDNS query to $ip:$port for '$queryHost' failed: ${e.message}")
                null
            } finally {
                handle.dispose()
            }
        }
    }

    internal fun parseTsdnsResponse(response: String): Pair<String, Int>? {
        val firstEntry = response.split(',').firstOrNull()?.trim() ?: return null
        if (firstEntry.isEmpty() || firstEntry.startsWith("404") || firstEntry.equals("NORESPONSE", ignoreCase = true)) {
            return null
        }
        return when (val parsed = parseInput(firstEntry)) {
            ParsedInput.Invalid -> null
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
                        },
                    )
                } catch (e: Throwable) {
                    Log.w(TAG, "Android DnsResolver SRV call failed for '$srvName'", e)
                    if (cont.isActive) cont.resume(emptyList())
                }
            }
        } ?: emptyList()
    }

    private suspend fun queryHostIpViaAndroidDnsResolver(host: String): String? {
        return withTimeoutOrNull(DNS_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val cancelSignal = CancellationSignal()
                cont.invokeOnCancellation { cancelSignal.cancel() }

                try {
                    DnsResolver.getInstance().query(
                        null,
                        host,
                        DnsResolver.FLAG_EMPTY,
                        Dispatchers.IO.asExecutor(),
                        cancelSignal,
                        object : DnsResolver.Callback<List<InetAddress>> {
                            override fun onAnswer(answer: List<InetAddress>, rcode: Int) {
                                if (!cont.isActive) return
                                val preferred = if (rcode == 0) {
                                    answer.firstOrNull { it is Inet4Address } ?: answer.firstOrNull()
                                } else {
                                    null
                                }
                                cont.resume(preferred?.hostAddress?.takeIf { it.isNotBlank() })
                            }

                            override fun onError(error: DnsResolver.DnsException) {
                                Log.d(TAG, "Android DnsResolver A/AAAA error for '$host': ${error.message}")
                                if (cont.isActive) cont.resume(null)
                            }
                        },
                    )
                } catch (e: Throwable) {
                    Log.w(TAG, "Android DnsResolver A/AAAA call failed for '$host'", e)
                    if (cont.isActive) cont.resume(null)
                }
            }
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

            if (type == TYPE_SRV && rrClass == CLASS_IN && rdLength > 6) {
                val priority = readUint16(msg, rdataStart)
                val weight = readUint16(msg, rdataStart + 2)
                val port = readUint16(msg, rdataStart + 4)
                val target = readDnsName(msg, rdataStart + 6, initialEndLimit = rdataEnd)?.trimEnd('.')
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

    private fun readDnsName(msg: ByteArray, start: Int, initialEndLimit: Int = msg.size): String? {
        val labels = mutableListOf<String>()
        var pos = start
        var limit = initialEndLimit.coerceAtMost(msg.size)
        var jumps = 0
        val visitedPointers = mutableSetOf<Int>()
        while (pos < limit) {
            val len = msg[pos].toInt() and 0xFF
            when {
                len == 0 -> return labels.joinToString(".")
                (len and 0xC0) == 0xC0 -> {
                    if (pos + 1 >= limit || ++jumps > 16) return null
                    val ptr = ((len and 0x3F) shl 8) or (msg[pos + 1].toInt() and 0xFF)
                    if (ptr >= msg.size || !visitedPointers.add(ptr)) return null
                    pos = ptr
                    limit = msg.size
                }
                (len and 0xC0) != 0 -> return null
                else -> {
                    if (pos + 1 + len > limit) return null
                    labels.add(String(msg, pos + 1, len, Charsets.US_ASCII))
                    pos += 1 + len
                }
            }
        }
        return null
    }

    private fun logInfo(message: String) {
        runCatching { Log.i(TAG, message) }
    }
}
