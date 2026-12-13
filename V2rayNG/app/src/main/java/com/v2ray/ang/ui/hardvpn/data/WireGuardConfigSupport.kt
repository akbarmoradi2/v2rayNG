package com.v2ray.ang.ui.hardvpn.data

/**
 * Pure, Android-free structural summary of a WireGuard / AmneziaWG
 * configuration text (wg-quick format).
 *
 * This is only a pre-import sanity check and metadata extractor (peer count,
 * AmneziaWG obfuscation parameter presence). The authoritative validation is
 * always the genuine AmneziaWG parser ([org.amnezia.awg.config.Config.parse])
 * inside [WireGuardEngine] at import and at connect time; nothing here
 * reimplements the engine, keys are never logged or shown by the UI layer,
 * and the raw text is stored exactly as the user provided it.
 */
object WireGuardConfigSupport {

    data class Summary(
        val peerCount: Int,
        val isAmnezia: Boolean,
        val error: String?,
    )

    private val AMNEZIA_KEYS = setOf("jc", "jmin", "jmax", "s1", "s2", "h1", "h2", "h3", "h4")

    fun summarize(text: String): Summary {
        if (text.isBlank()) return Summary(0, false, "Configuration is empty")
        var inInterface = false
        var inPeer = false
        var seenInterface = false
        var peers = 0
        var hasPrivateKey = false
        var peerHasPublicKey = false
        var peerHasEndpoint = false
        var amnezia = false

        fun closePeer() {
            if (inPeer && (!peerHasPublicKey || !peerHasEndpoint)) {
                // Recorded below via flags reset; validity decided after scan.
            }
        }

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            when {
                line.equals("[Interface]", ignoreCase = true) -> {
                    closePeer()
                    inInterface = true; inPeer = false; seenInterface = true
                }
                line.equals("[Peer]", ignoreCase = true) -> {
                    closePeer()
                    inPeer = true; inInterface = false; peers++
                    peerHasPublicKey = false; peerHasEndpoint = false
                }
                else -> {
                    val key = line.substringBefore('=').trim().lowercase()
                    val value = line.substringAfter('=', "").trim()
                    if (value.isEmpty()) continue
                    when {
                        inInterface && key == "privatekey" -> hasPrivateKey = true
                        inInterface && key in AMNEZIA_KEYS -> amnezia = true
                        inPeer && key == "publickey" -> peerHasPublicKey = true
                        inPeer && key == "endpoint" -> peerHasEndpoint = true
                    }
                }
            }
        }
        closePeer()

        val error = when {
            !seenInterface -> "Missing [Interface] section"
            !hasPrivateKey -> "Missing PrivateKey in [Interface]"
            peers == 0 -> "Missing [Peer] section"
            !peerHasPublicKey -> "Missing PublicKey in [Peer]"
            !peerHasEndpoint -> "Missing Endpoint in [Peer]"
            else -> null
        }
        return Summary(peers, amnezia, error)
    }

    /** Suggested display name from a file name such as `office-awg.conf`; never from config contents. */
    fun suggestedName(fileName: String?): String {
        val base = fileName?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.removeSuffix(".conf")?.trim().orEmpty()
        return base.take(48)
    }
}
