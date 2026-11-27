package com.netpulse.app.network

import java.io.ByteArrayOutputStream
import java.net.InetAddress
import kotlin.random.Random

data class DnsParsedResponse(
    val transactionId: Int,
    val isResponse: Boolean,
    val rcode: Int,
    val answerCount: Int,
    val ipv4Answers: List<String>,
    val ipv6Answers: List<String>
) {
    val isSuccess: Boolean get() = isResponse && rcode == 0
}

data class ParsedIpv4UdpPacket(
    val srcIpBytes: ByteArray,
    val dstIpBytes: ByteArray,
    val srcPort: Int,
    val dstPort: Int,
    val payload: ByteArray
)

object DnsWireProtocol {

    const val TYPE_A = 1
    const val TYPE_AAAA = 28

    fun randomTxId(): Int = Random.nextInt(1, 65535)

    fun buildQueryPacket(
        domain: String,
        txId: Int = randomTxId(),
        qType: Int = TYPE_A
    ): ByteArray {
        val out = ByteArrayOutputStream(64)
        // Header: ID (2), Flags 0x0100 RD=1 (2), QDCOUNT=1 (2), AN=0, NS=0, AR=0
        out.write((txId shr 8) and 0xFF)
        out.write(txId and 0xFF)
        out.write(0x01)
        out.write(0x00)
        out.write(0x00); out.write(0x01)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)

        // QNAME labels
        val labels = domain.trim().trimEnd('.').split('.').filter { it.isNotEmpty() }
        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            val len = bytes.size.coerceAtMost(63)
            out.write(len)
            out.write(bytes, 0, len)
        }
        out.write(0x00) // terminator

        // QTYPE & QCLASS=IN(1)
        out.write((qType shr 8) and 0xFF)
        out.write(qType and 0xFF)
        out.write(0x00)
        out.write(0x01)
        return out.toByteArray()
    }

    fun extractQueryDomain(dnsPayload: ByteArray): String? {
        if (dnsPayload.size < 13) return null
        val sb = StringBuilder()
        var offset = 12
        var guard = 0
        while (offset < dnsPayload.size && guard < 64) {
            guard++
            val len = dnsPayload[offset].toInt() and 0xFF
            if (len == 0) break
            if ((len and 0xC0) == 0xC0) break
            offset++
            if (offset + len > dnsPayload.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(dnsPayload, offset, len, Charsets.US_ASCII))
            offset += len
        }
        return sb.toString().ifEmpty { null }
    }

    fun parseResponse(packet: ByteArray, length: Int = packet.size): DnsParsedResponse {
        if (length < 12) {
            return DnsParsedResponse(0, false, -1, 0, emptyList(), emptyList())
        }
        val txId = ((packet[0].toInt() and 0xFF) shl 8) or (packet[1].toInt() and 0xFF)
        val flags = ((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF)
        val isResponse = (flags and 0x8000) != 0
        val rcode = flags and 0x000F
        val qdCount = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
        val anCount = ((packet[6].toInt() and 0xFF) shl 8) or (packet[7].toInt() and 0xFF)

        var offset = 12
        // Skip questions
        repeat(qdCount) {
            offset = skipDnsName(packet, length, offset)
            if (offset < 0 || offset + 4 > length) {
                return DnsParsedResponse(txId, isResponse, rcode, anCount, emptyList(), emptyList())
            }
            offset += 4 // QTYPE + QCLASS
        }

        val ipv4 = mutableListOf<String>()
        val ipv6 = mutableListOf<String>()

        repeat(anCount) {
            offset = skipDnsName(packet, length, offset)
            if (offset < 0 || offset + 10 > length) return@repeat
            val rType = ((packet[offset].toInt() and 0xFF) shl 8) or (packet[offset + 1].toInt() and 0xFF)
            val rdLen = ((packet[offset + 8].toInt() and 0xFF) shl 8) or (packet[offset + 9].toInt() and 0xFF)
            offset += 10
            if (offset + rdLen > length) return@repeat

            if (rType == TYPE_A && rdLen == 4) {
                val ip = "${packet[offset].toInt() and 0xFF}.${packet[offset + 1].toInt() and 0xFF}." +
                    "${packet[offset + 2].toInt() and 0xFF}.${packet[offset + 3].toInt() and 0xFF}"
                ipv4.add(ip)
            } else if (rType == TYPE_AAAA && rdLen == 16) {
                runCatching {
                    val addr = InetAddress.getByAddress(packet.copyOfRange(offset, offset + 16))
                    addr.hostAddress?.let { ipv6.add(it) }
                }
            }
            offset += rdLen
        }

        return DnsParsedResponse(txId, isResponse, rcode, anCount, ipv4, ipv6)
    }

    private fun skipDnsName(packet: ByteArray, length: Int, startOffset: Int): Int {
        var offset = startOffset
        var steps = 0
        while (offset < length && steps < 128) {
            steps++
            val len = packet[offset].toInt() and 0xFF
            if (len == 0) return offset + 1
            if ((len and 0xC0) == 0xC0) return offset + 2
            offset += 1 + len
        }
        return -1
    }

    /** Checks RFC 2544 / Clash Fake-IP range 198.18.0.0/15 (198.18.0.0 - 198.19.255.255) */
    fun isFakeIp(ip: String?): Boolean {
        if (ip.isNullOrBlank()) return false
        val parts = ip.trim().split('.')
        if (parts.size != 4) return false
        val o1 = parts[0].toIntOrNull() ?: return false
        val o2 = parts[1].toIntOrNull() ?: return false
        return o1 == 198 && (o2 == 18 || o2 == 19)
    }

    fun parseIpv4UdpPacket(raw: ByteArray, length: Int): ParsedIpv4UdpPacket? {
        if (length < 28) return null
        val version = (raw[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (raw[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return null
        val protocol = raw[9].toInt() and 0xFF
        if (protocol != 17) return null // UDP = 17

        val srcIp = raw.copyOfRange(12, 16)
        val dstIp = raw.copyOfRange(16, 20)
        val srcPort = ((raw[ihl].toInt() and 0xFF) shl 8) or (raw[ihl + 1].toInt() and 0xFF)
        val dstPort = ((raw[ihl + 2].toInt() and 0xFF) shl 8) or (raw[ihl + 3].toInt() and 0xFF)
        val udpLen = ((raw[ihl + 4].toInt() and 0xFF) shl 8) or (raw[ihl + 5].toInt() and 0xFF)
        val payloadLen = (udpLen - 8).coerceAtMost(length - ihl - 8)
        if (payloadLen <= 0) return null
        val payload = raw.copyOfRange(ihl + 8, ihl + 8 + payloadLen)
        return ParsedIpv4UdpPacket(srcIp, dstIp, srcPort, dstPort, payload)
    }

    fun buildIpv4UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        udpPayload: ByteArray
    ): ByteArray {
        val ipHeaderLen = 20
        val udpLen = 8 + udpPayload.size
        val totalLen = ipHeaderLen + udpLen
        val packet = ByteArray(totalLen)

        // IPv4 Header
        packet[0] = 0x45.toByte() // Version 4, IHL 5
        packet[1] = 0x00.toByte() // TOS
        packet[2] = ((totalLen shr 8) and 0xFF).toByte()
        packet[3] = (totalLen and 0xFF).toByte()
        val id = randomTxId()
        packet[4] = ((id shr 8) and 0xFF).toByte()
        packet[5] = (id and 0xFF).toByte()
        packet[6] = 0x40.toByte() // Don't Fragment
        packet[7] = 0x00.toByte()
        packet[8] = 64.toByte()   // TTL
        packet[9] = 17.toByte()   // UDP
        // Checksum bytes 10..11 computed below
        System.arraycopy(srcIp, 0, packet, 12, 4)
        System.arraycopy(dstIp, 0, packet, 16, 4)

        val ipChecksum = computeChecksum(packet, 0, ipHeaderLen)
        packet[10] = ((ipChecksum shr 8) and 0xFF).toByte()
        packet[11] = (ipChecksum and 0xFF).toByte()

        // UDP Header
        packet[20] = ((srcPort shr 8) and 0xFF).toByte()
        packet[21] = (srcPort and 0xFF).toByte()
        packet[22] = ((dstPort shr 8) and 0xFF).toByte()
        packet[23] = (dstPort and 0xFF).toByte()
        packet[24] = ((udpLen shr 8) and 0xFF).toByte()
        packet[25] = (udpLen and 0xFF).toByte()
        System.arraycopy(udpPayload, 0, packet, 28, udpPayload.size)

        val udpChecksum = computeUdpChecksum(srcIp, dstIp, packet, 20, udpLen)
        packet[26] = ((udpChecksum shr 8) and 0xFF).toByte()
        packet[27] = (udpChecksum and 0xFF).toByte()

        return packet
    }

    fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum shr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum shr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun computeUdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        packet: ByteArray,
        udpOffset: Int,
        udpLen: Int
    ): Int {
        var sum = 0L
        // Pseudo-header: srcIp (4), dstIp (4), zero+proto (2), udpLen (2)
        sum += ((srcIp[0].toInt() and 0xFF) shl 8) or (srcIp[1].toInt() and 0xFF)
        sum += ((srcIp[2].toInt() and 0xFF) shl 8) or (srcIp[3].toInt() and 0xFF)
        sum += ((dstIp[0].toInt() and 0xFF) shl 8) or (dstIp[1].toInt() and 0xFF)
        sum += ((dstIp[2].toInt() and 0xFF) shl 8) or (dstIp[3].toInt() and 0xFF)
        sum += 17L
        sum += udpLen.toLong()

        var i = udpOffset
        val end = udpOffset + udpLen
        while (i + 1 < end) {
            val word = ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (packet[i].toInt() and 0xFF) shl 8
        }
        while ((sum shr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum shr 16)
        }
        val result = (sum.inv() and 0xFFFF).toInt()
        return if (result == 0) 0xFFFF else result
    }
}
