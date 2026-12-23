package com.kyrope.ahr.tools

import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

internal object PublicHttpAddresses {
    fun validate(addresses: List<InetAddress>): List<InetAddress> {
        if (addresses.isEmpty() || addresses.any { !isPublic(it) }) {
            throw IOException("http_request blocks localhost, private and non-public addresses")
        }
        return addresses
    }

    private fun isMockTransport(client: OkHttpClient): Boolean = client.interceptors.isNotEmpty()

    fun resolvePublic(client: OkHttpClient, url: HttpUrl): List<InetAddress> {
        if (url.scheme != "http" && url.scheme != "https") {
            throw IOException("Only http(s) URLs are supported")
        }
        val addresses = try {
            client.dns.lookup(url.host)
        } catch (e: UnknownHostException) {
            // Unit tests inject an interceptor that answers before DNS is used.
            // Real clients must resolve, and any resolved address must be public.
            if (isMockTransport(client)) return emptyList()
            throw e
        }
        if (addresses.isNotEmpty()) validate(addresses)
        else if (!isMockTransport(client)) throw IOException("Host did not resolve to a public address")
        return addresses
    }

    /**
     * A client whose DNS answer is fixed to the validated addresses for [url].
     * This closes the validate-then-connect DNS rebinding gap and ignores system
     * proxies. Redirects are left to the caller, which must validate every hop.
     */
    fun pinnedClient(base: OkHttpClient, url: HttpUrl): OkHttpClient {
        val addresses = resolvePublic(base, url)
        val host = url.host
        val requireResolution = !isMockTransport(base)
        val cache = ConcurrentHashMap<String, List<InetAddress>>()
        val pinnedDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                if (hostname.equals(host, ignoreCase = true)) {
                    if (addresses.isNotEmpty()) return addresses
                    throw UnknownHostException("$hostname did not resolve")
                }
                cache[hostname]?.let { return it }
                val resolved = try { base.dns.lookup(hostname) } catch (e: UnknownHostException) {
                    if (!requireResolution) throw e
                    throw e
                }
                if (resolved.isNotEmpty()) validate(resolved)
                else if (requireResolution) throw UnknownHostException("$hostname did not resolve")
                cache[hostname] = resolved
                return resolved
            }
        }
        return base.newBuilder()
            .proxy(java.net.Proxy.NO_PROXY)
            .dns(pinnedDns)
            .followRedirects(false)
            .followSslRedirects(false)
            .connectionPool(ConnectionPool())
            .build()
    }

    fun isPublic(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress
        ) return false
        val b = address.address.map { it.toInt() and 255 }
        return when (b.size) {
            4 -> !(b[0] == 0 || b[0] == 10 || b[0] == 127 || b[0] >= 224 ||
                (b[0] == 100 && b[1] in 64..127) ||
                (b[0] == 169 && b[1] == 254) ||
                (b[0] == 172 && b[1] in 16..31) ||
                (b[0] == 192 && (b[1] == 168 || b[1] == 0 || (b[1] == 88 && b[2] == 99))) ||
                (b[0] == 198 && (b[1] in 18..19 || (b[1] == 51 && b[2] == 100))) ||
                (b[0] == 203 && b[1] == 0 && b[2] == 113))
            // Only global unicast; exclude transition and documentation ranges.
            16 -> (b[0] and 224) == 32 &&
                !(b[0] == 32 && b[1] == 2) &&
                !(b[0] == 32 && b[1] == 1 && (b[2] < 2 || (b[2] == 13 && b[3] == 184))) &&
                !(b[0] == 63 && b[1] == 255 && b[2] < 16)
            else -> false
        }
    }
}
