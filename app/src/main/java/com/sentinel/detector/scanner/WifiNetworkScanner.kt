package com.sentinel.detector.scanner

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.sentinel.detector.domain.classifier.RiskClassifier
import com.sentinel.detector.domain.model.WifiDeviceFinding
import com.sentinel.detector.domain.model.WifiNetworkSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class WifiScanUiState(
    val isScanning: Boolean = false,
    val progress: Float = 0f,
    val networkSummary: WifiNetworkSummary = WifiNetworkSummary(false, null, null, null, null),
    val findings: List<WifiDeviceFinding> = emptyList(),
    val statusMessage: String = "Ready to scan nearby Wi-Fi APs and current local LAN.",
    val errorMessage: String? = null,
    val lastScanCompletedAt: Long? = null
)

class WifiNetworkScanner(
    private val context: Context
) {
    private val tag = "SentinelWiFi"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(WifiScanUiState())
    val state: StateFlow<WifiScanUiState> = _state.asStateFlow()

    private val isScanningFlag = AtomicBoolean(false)
    private var scanJob: Job? = null

    private data class MutableHostInfo(
        val id: String,
        val ip: String,
        var hostname: String? = null,
        var macAddress: String? = null,
        val discoveryMethods: MutableSet<String> = linkedSetOf(),
        val openPorts: MutableSet<Int> = sortedSetOf(),
        val serviceNames: MutableSet<String> = linkedSetOf(),
        var ssdpServerInfo: String? = null,
        var rssiDbm: Int? = null,
        var frequencyMhz: Int? = null,
        var isSoftApCandidate: Boolean = false
    )

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun inspectNetworkSummary(): WifiNetworkSummary {
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return WifiNetworkSummary(false, null, null, null, null)

        val activeNetwork = connectivity.activeNetwork
        val caps = activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
        val wifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        if (!wifiConnected) {
            return WifiNetworkSummary(false, null, null, null, null)
        }

        val linkProps = connectivity.getLinkProperties(activeNetwork)
        val ipv4Link = linkProps?.linkAddresses?.firstOrNull { it.address is Inet4Address }
        val localIp = ipv4Link?.address?.hostAddress
        val prefix = ipv4Link?.prefixLength ?: 24
        val subnetCidr = localIp?.let { ip ->
            val parts = ip.split(".")
            if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}.0/${prefix.coerceAtLeast(24)}" else null
        }

        val gatewayIp = linkProps?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val rawSsid = runCatching { wifiManager?.connectionInfo?.ssid }.getOrNull()
        val cleanSsid = rawSsid
            ?.trim('"')
            ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }

        return WifiNetworkSummary(
            isConnectedToWifi = true,
            ssid = cleanSsid,
            localIp = localIp,
            subnetCidr = subnetCidr,
            gatewayIp = gatewayIp
        )
    }

    fun refreshNetworkSummary() {
        _state.update { it.copy(networkSummary = inspectNetworkSummary()) }
    }

    fun startScan(
        enableActivePortProbe: Boolean = true,
        enableMdnsAndSsdp: Boolean = true,
        onCompleted: (List<WifiDeviceFinding>, Long, Long) -> Unit = { _, _, _ -> }
    ) {
        if (!isScanningFlag.compareAndSet(false, true)) {
            _state.update { it.copy(statusMessage = "Wi-Fi scan already in progress.") }
            return
        }

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiRadioOn = wifiManager?.isWifiEnabled == true
        val summary = inspectNetworkSummary()

        if (!wifiRadioOn && !summary.isConnectedToWifi) {
            isScanningFlag.set(false)
            _state.update {
                it.copy(
                    isScanning = false,
                    networkSummary = summary,
                    errorMessage = "Wi-Fi is turned off. Enable Wi-Fi to scan nearby camera SoftAP hotspots and local networks."
                )
            }
            return
        }

        if (!PermissionHelper.canRunBasicWifiDiscovery(context)) {
            isScanningFlag.set(false)
            _state.update {
                it.copy(
                    isScanning = false,
                    networkSummary = summary,
                    errorMessage = "Missing Nearby Wi-Fi / Location permission required by Android."
                )
            }
            return
        }

        val startedAt = System.currentTimeMillis()
        _state.value = WifiScanUiState(
            isScanning = true,
            progress = 0.05f,
            networkSummary = summary,
            findings = emptyList(),
            statusMessage = if (summary.isConnectedToWifi) {
                "Scanning nearby Wi-Fi APs + LAN ${summary.subnetCidr ?: ""}..."
            } else {
                "Not joined to a router — scanning nearby Wi-Fi camera SoftAPs / hotspots..."
            },
            errorMessage = null
        )

        scanJob = scope.launch {
            val hostMap = ConcurrentHashMap<String, MutableHostInfo>()
            val nsdListeners = mutableListOf<Pair<NsdManager, NsdManager.DiscoveryListener>>()

            try {
                // Phase 1: Nearby Wi-Fi Access Points / SoftAP hotspots (works even when disconnected from router!)
                if (wifiManager != null) {
                    val apResults = scanNearbyAccessPoints(wifiManager)
                    apResults.forEach { ap ->
                        val bssid = ap.BSSID?.uppercase() ?: return@forEach
                        @Suppress("DEPRECATION")
                        val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            ap.wifiSsid?.toString()?.trim('"')
                        } else {
                            ap.SSID
                        }?.takeIf { it.isNotBlank() }

                        val key = "ap_$bssid"
                        hostMap[key] = MutableHostInfo(
                            id = key,
                            ip = "Wi-Fi AP",
                            hostname = ssid ?: "<Hidden SSID>",
                            macAddress = bssid,
                            discoveryMethods = linkedSetOf("Wi-Fi Scan (802.11 Beacon)"),
                            serviceNames = linkedSetOf(ap.capabilities.ifBlank { "Wi-Fi Hotspot" }),
                            ssdpServerInfo = "${ap.frequency} MHz • ${ap.capabilities}",
                            rssiDbm = ap.level,
                            frequencyMhz = ap.frequency,
                            isSoftApCandidate = true
                        )
                    }
                    Log.i(tag, "Nearby Wi-Fi AP scan returned ${apResults.size} access point(s)")
                    _state.update {
                        it.copy(
                            progress = if (summary.isConnectedToWifi) 0.25f else 0.85f,
                            findings = buildSortedFindings(hostMap),
                            statusMessage = if (summary.isConnectedToWifi) {
                                "Found ${apResults.size} nearby Wi-Fi AP(s); inspecting LAN ${summary.subnetCidr ?: ""}..."
                            } else {
                                "Scanned ${apResults.size} nearby Wi-Fi AP(s) (join a Wi-Fi network to also scan LAN IP hosts)."
                            }
                        )
                    }
                }

                // Phase 2: Local Subnet LAN Discovery (if currently connected to a Wi-Fi network)
                if (summary.isConnectedToWifi && summary.localIp != null) {
                    val arpMap = readArpTableSafely()
                    arpMap.forEach { (ip, mac) ->
                        hostMap.computeIfAbsent(ip) { MutableHostInfo(id = ip, ip = ip) }.apply {
                            macAddress = mac
                            discoveryMethods.add("ARP")
                        }
                    }

                    if (enableMdnsAndSsdp) {
                        startNsdDiscovery(hostMap, nsdListeners)
                        launch { discoverSsdpDevices(hostMap) }
                    }

                    val targetIps = buildLocalSubnetIps(summary.localIp)
                    val totalTargets = targetIps.size.coerceAtLeast(1)
                    val completedCounter = AtomicInteger(0)
                    val semaphore = Semaphore(24)

                    val probePorts = if (enableActivePortProbe) {
                        listOf(80, 443, 554, 8000, 8080, 8554, 8899, 37777)
                    } else {
                        emptyList()
                    }

                    targetIps.map { ip ->
                        async {
                            semaphore.withPermit {
                                probeHostSafely(ip, summary.localIp, probePorts, hostMap)
                                val done = completedCounter.incrementAndGet()
                                if (done % 12 == 0 || done == totalTargets) {
                                    val currentFindings = buildSortedFindings(hostMap)
                                    _state.update { state ->
                                        state.copy(
                                            progress = 0.25f + (0.72f * (done.toFloat() / totalTargets)),
                                            findings = currentFindings,
                                            statusMessage = "Inspecting LAN ($done/$totalTargets hosts) • ${currentFindings.size} total items"
                                        )
                                    }
                                }
                            }
                        }
                    }.awaitAll()

                    if (enableMdnsAndSsdp) {
                        delay(650L)
                    }
                }

                val finalFindings = buildSortedFindings(hostMap)
                val completedAt = System.currentTimeMillis()
                val apCount = finalFindings.count { it.isSoftApCandidate }
                val lanCount = finalFindings.size - apCount
                val doneMsg = if (summary.isConnectedToWifi) {
                    "Wi-Fi scan complete: $apCount nearby AP(s) and $lanCount LAN host(s)."
                } else {
                    "Nearby AP scan complete: $apCount Wi-Fi AP(s) found (connect to Wi-Fi to also scan LAN hosts)."
                }

                _state.update {
                    it.copy(
                        isScanning = false,
                        progress = 1f,
                        findings = finalFindings,
                        statusMessage = doneMsg,
                        errorMessage = null,
                        lastScanCompletedAt = completedAt
                    )
                }
                onCompleted(finalFindings, startedAt, completedAt)
            } catch (ce: CancellationException) {
                val partial = buildSortedFindings(hostMap)
                _state.update {
                    it.copy(
                        isScanning = false,
                        progress = 0f,
                        findings = partial,
                        statusMessage = "Wi-Fi scan stopped (${partial.size} item(s) found)."
                    )
                }
            } catch (t: Throwable) {
                Log.e(tag, "Wi-Fi discovery error", t)
                _state.update {
                    it.copy(
                        isScanning = false,
                        progress = 0f,
                        errorMessage = "Wi-Fi discovery error: ${t.message ?: "unexpected failure"}",
                        statusMessage = "Wi-Fi scan encountered an error."
                    )
                }
            } finally {
                nsdListeners.forEach { (nsdManager, listener) ->
                    runCatching { nsdManager.stopServiceDiscovery(listener) }
                }
                isScanningFlag.set(false)
            }
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private suspend fun scanNearbyAccessPoints(wifiManager: WifiManager): List<ScanResult> {
        val scanCompleted = CompletableDeferred<Unit>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                    scanCompleted.complete(Unit)
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
                ContextCompat.RECEIVER_EXPORTED
            )
            val triggered = wifiManager.startScan()
            if (triggered) {
                withTimeoutOrNull(3500L) { scanCompleted.await() }
            }
        }
        runCatching { context.unregisterReceiver(receiver) }
        return runCatching { wifiManager.scanResults }.getOrDefault(emptyList())
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
    }

    fun clearResults() {
        if (isScanningFlag.get()) return
        _state.update {
            it.copy(
                findings = emptyList(),
                progress = 0f,
                statusMessage = "Cleared previous Wi-Fi results.",
                errorMessage = null
            )
        }
    }

    fun release() {
        stopScan()
    }

    private fun buildLocalSubnetIps(localIp: String): List<String> {
        val parts = localIp.split(".")
        if (parts.size != 4) return emptyList()
        val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
        return (1..254).map { "$prefix.$it" }
    }

    private fun probeHostSafely(
        ip: String,
        selfIp: String,
        probePorts: List<Int>,
        hostMap: ConcurrentHashMap<String, MutableHostInfo>
    ) {
        if (ip == selfIp) {
            hostMap.computeIfAbsent(ip) { MutableHostInfo(id = ip, ip = ip) }.apply {
                hostname = hostname ?: "This Device (Sentinel)"
                discoveryMethods.add("Local Interface")
            }
            return
        }

        val address = runCatching { InetAddress.getByName(ip) }.getOrNull() ?: return
        val reachable = runCatching { address.isReachable(280) }.getOrDefault(false)

        val openPorts = mutableListOf<Int>()
        if (probePorts.isNotEmpty()) {
            val portsToCheck = if (reachable) probePorts else listOf(80, 443, 554, 8000, 8080)
            for (port in portsToCheck) {
                if (isTcpPortOpen(ip, port, timeoutMs = 220)) {
                    openPorts.add(port)
                }
            }
        }

        if (reachable || openPorts.isNotEmpty()) {
            val resolvedHost = runCatching { address.canonicalHostName }
                .getOrNull()
                ?.takeIf { it.isNotBlank() && it != ip }

            val entry = hostMap.computeIfAbsent(ip) { MutableHostInfo(id = ip, ip = ip) }
            synchronized(entry) {
                if (resolvedHost != null && entry.hostname == null) {
                    entry.hostname = resolvedHost
                }
                if (reachable) entry.discoveryMethods.add("ICMP/Reachable")
                if (openPorts.isNotEmpty()) {
                    entry.discoveryMethods.add("Safe TCP Connect")
                    entry.openPorts.addAll(openPorts)
                }
            }
        }
    }

    private fun isTcpPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun startNsdDiscovery(
        hostMap: ConcurrentHashMap<String, MutableHostInfo>,
        registeredListeners: MutableList<Pair<NsdManager, NsdManager.DiscoveryListener>>
    ) {
        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val serviceTypes = listOf("_rtsp._tcp.", "_onvif._tcp.", "_http._tcp.")

        for (serviceType in serviceTypes) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onServiceLost(serviceInfo: NsdServiceInfo) {}

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    runCatching {
                        nsdManager.resolveService(
                            serviceInfo,
                            object : NsdManager.ResolveListener {
                                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                                override fun onServiceResolved(resolved: NsdServiceInfo) {
                                    @Suppress("DEPRECATION")
                                    val ip = resolved.host?.hostAddress ?: return
                                    val entry = hostMap.computeIfAbsent(ip) { MutableHostInfo(id = ip, ip = ip) }
                                    synchronized(entry) {
                                        entry.discoveryMethods.add("mDNS/NSD")
                                        entry.serviceNames.add("${resolved.serviceName} (${resolved.serviceType}:${resolved.port})")
                                        if (entry.hostname == null && resolved.serviceName.isNotBlank()) {
                                            entry.hostname = resolved.serviceName
                                        }
                                        if (resolved.port > 0) {
                                            entry.openPorts.add(resolved.port)
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }

            runCatching {
                nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                registeredListeners.add(nsdManager to listener)
            }
        }
    }

    private suspend fun discoverSsdpDevices(
        hostMap: ConcurrentHashMap<String, MutableHostInfo>
    ) = withContext(Dispatchers.IO) {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching {
            wifiManager?.createMulticastLock("sentinel_ssdp_lock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        try {
            val query = (
                "M-SEARCH * HTTP/1.1\r\n" +
                    "HOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\n" +
                    "MX: 2\r\n" +
                    "ST: ssdp:all\r\n\r\n"
                ).toByteArray(Charsets.UTF_8)

            DatagramSocket().use { socket ->
                socket.soTimeout = 1400
                val group = InetAddress.getByName("239.255.255.250")
                val request = DatagramPacket(query, query.size, group, 1900)
                socket.send(request)

                val buffer = ByteArray(2048)
                val deadline = System.currentTimeMillis() + 1800L
                while (System.currentTimeMillis() < deadline) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                        val senderIp = packet.address?.hostAddress ?: continue
                        val payload = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val serverLine = payload.lineSequence()
                            .firstOrNull { it.startsWith("SERVER:", ignoreCase = true) }
                            ?.substringAfter(":")?.trim()
                        val stLine = payload.lineSequence()
                            .firstOrNull { it.startsWith("ST:", ignoreCase = true) }
                            ?.substringAfter(":")?.trim()

                        val entry = hostMap.computeIfAbsent(senderIp) { MutableHostInfo(id = senderIp, ip = senderIp) }
                        synchronized(entry) {
                            entry.discoveryMethods.add("SSDP/UPnP")
                            val info = listOfNotNull(serverLine, stLine).joinToString(" • ")
                            if (info.isNotBlank()) {
                                entry.ssdpServerInfo = info
                                entry.serviceNames.add(info)
                            }
                        }
                    } catch (_: Throwable) {
                        break
                    }
                }
            }
        } catch (_: Throwable) {
            // Multicast may be restricted on some networks; fail gracefully
        } finally {
            runCatching {
                if (multicastLock?.isHeld == true) {
                    multicastLock.release()
                }
            }
        }
    }

    private fun readArpTableSafely(): Map<String, String> {
        val result = mutableMapOf<String, String>()
        runCatching {
            File("/proc/net/arp").takeIf { it.exists() && it.canRead() }?.forEachLine { line ->
                val tokens = line.trim().split(Regex("\\s+"))
                if (tokens.size >= 4 && tokens[0].contains(".")) {
                    val mac = tokens[3].uppercase()
                    if (mac != "00:00:00:00:00:00" && mac.length == 17) {
                        result[tokens[0]] = mac
                    }
                }
            }
        }
        return result
    }

    private fun buildSortedFindings(
        hostMap: ConcurrentHashMap<String, MutableHostInfo>
    ): List<WifiDeviceFinding> {
        val macRestrictedNote = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Unavailable (Android 10+ OS privacy restricts ARP/MAC)"
        } else {
            "Not present in local ARP cache"
        }

        return hostMap.values.map { info ->
            val mac = info.macAddress
            val classification = if (info.isSoftApCandidate) {
                RiskClassifier.classifyWifiAccessPoint(
                    ssid = info.hostname,
                    bssid = mac,
                    rssiDbm = info.rssiDbm ?: -100,
                    capabilities = info.serviceNames.firstOrNull().orEmpty()
                )
            } else {
                RiskClassifier.classifyWifiDevice(
                    ipAddress = info.ip,
                    hostname = info.hostname,
                    macAddress = mac,
                    openPorts = info.openPorts.toList(),
                    serviceNames = info.serviceNames.toList(),
                    ssdpServerInfo = info.ssdpServerInfo
                )
            }

            WifiDeviceFinding(
                id = info.id,
                ipAddress = info.ip,
                hostname = info.hostname,
                macAddress = mac,
                macAvailabilityNote = if (mac != null) {
                    if (info.isSoftApCandidate) "802.11 BSSID" else "Resolved via local ARP"
                } else {
                    macRestrictedNote
                },
                vendorHint = RiskClassifier.resolveMacOuiVendor(mac),
                discoveryMethods = info.discoveryMethods.toList(),
                openPorts = info.openPorts.toList(),
                serviceNames = info.serviceNames.toList(),
                ssdpServerInfo = info.ssdpServerInfo,
                rssiDbm = info.rssiDbm,
                frequencyMhz = info.frequencyMhz,
                isSoftApCandidate = info.isSoftApCandidate,
                riskLevel = classification.riskLevel,
                confidencePercent = classification.confidencePercent,
                classificationSummary = classification.summary,
                evidence = classification.evidence,
                lastSeenMillis = System.currentTimeMillis()
            )
        }.sortedWith(
            compareByDescending<WifiDeviceFinding> { it.riskLevel.ordinal }
                .thenByDescending { it.confidencePercent }
                .thenByDescending { it.rssiDbm ?: Int.MIN_VALUE }
                .thenBy { it.ipAddress }
        )
    }
}
