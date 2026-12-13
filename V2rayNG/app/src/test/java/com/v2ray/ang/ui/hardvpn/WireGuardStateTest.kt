package com.v2ray.ang.ui.hardvpn

import com.v2ray.ang.ui.hardvpn.data.WireGuardEngine
import org.amnezia.awg.backend.Tunnel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Tri-state backend state mapping: a failed state query is UNKNOWN and must
 * never be interpreted as DOWN, because another VPN engine may only start
 * after the WireGuard tunnel's termination is positively confirmed.
 */
class WireGuardStateTest {

    @Test
    fun upAndDownMapThrough() {
        assertEquals(
            WireGuardEngine.TunnelState.UP,
            WireGuardEngine.resolveState { Tunnel.State.UP },
        )
        assertEquals(
            WireGuardEngine.TunnelState.DOWN,
            WireGuardEngine.resolveState { Tunnel.State.DOWN },
        )
    }

    @Test
    fun queryFailureIsUnknownNeverDown() {
        assertEquals(
            WireGuardEngine.TunnelState.UNKNOWN,
            WireGuardEngine.resolveState { throw IllegalStateException("backend not ready") },
        )
        assertEquals(
            WireGuardEngine.TunnelState.UNKNOWN,
            WireGuardEngine.resolveState { throw NullPointerException("no service") },
        )
    }
}
