package pion.tech.pionbase.feature.gamevpn.domain

import pion.tech.pionbase.feature.gamevpn.model.WireGuardSessionConfig
import java.util.Base64

object GameVpnConfigValidator {
    fun validate(config: WireGuardSessionConfig, nowEpochMs: Long): Boolean =
        config.sessionId.isNotBlank() &&
            isValidHost(config.endpointHost) &&
            config.endpointPort in 1..65535 &&
            isWireGuardKey(config.serverPublicKey) &&
            config.clientAddresses.isNotEmpty() && config.clientAddresses.all(::isCidr) &&
            config.allowedIps.isNotEmpty() && config.allowedIps.all(::isCidr) &&
            config.dnsServers.all(::isIp) &&
            config.expiresAtEpochMs > nowEpochMs &&
            config.gamePackageName.isNotBlank()

    private fun isValidHost(value: String): Boolean = value.isNotBlank() && value.length <= 253 &&
        (isIp(value) || value.matches(Regex("(?=.{1,253}$)([A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)*[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")))

    private fun isIp(value: String): Boolean {
        if (value.contains(':')) return value.matches(Regex("[0-9A-Fa-f:]+")) && value.count { it == ':' } >= 2
        val parts = value.split('.')
        return parts.size == 4 && parts.all { part -> part.isNotEmpty() && part.length <= 3 && part.toIntOrNull() in 0..255 }
    }

    private fun isCidr(value: String): Boolean {
        val parts = value.split('/')
        if (parts.size != 2 || !isIp(parts[0])) return false
        val max = if (parts[0].contains(':')) 128 else 32
        return parts[1].toIntOrNull() in 0..max
    }

    private fun isWireGuardKey(value: String): Boolean = runCatching { Base64.getDecoder().decode(value).size == 32 }.getOrDefault(false)
}

object ByteRateCalculator {
    fun bitsPerSecond(previousBytes: Long, currentBytes: Long, elapsedMillis: Long): Long {
        if (previousBytes < 0 || currentBytes < previousBytes || elapsedMillis <= 0) return 0
        return ((currentBytes - previousBytes) * 8_000L / elapsedMillis).coerceAtLeast(0)
    }
}
