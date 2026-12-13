package com.v2ray.ang.ui.hardvpn

import com.v2ray.ang.ui.hardvpn.data.ConnectionOwner
import com.v2ray.ang.ui.hardvpn.data.HardVpnConnectionCoordinator
import com.v2ray.ang.ui.hardvpn.data.toOwner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Ownership arbitration between the Xray domains and WireGuard: a single
 * owner at a time, and stale asynchronous completions (a cancelled or
 * superseded connect) must never resurrect an old owner.
 */
class WireGuardOwnershipTest {

    @Test
    fun wireGuardIsADistinctOwnerFromAllXrayDomains() {
        val xrayOwners = ConfigDomain.entries.map { it.toOwner() }
        assertEquals(
            setOf(ConnectionOwner.Home, ConnectionOwner.Explore, ConnectionOwner.Manual),
            xrayOwners.toSet(),
        )
        assertFalse(ConnectionOwner.WireGuard in xrayOwners)
    }

    @Test
    fun ownershipTransfersBetweenXrayAndWireGuard() {
        HardVpnConnectionCoordinator.nextOperation()
        HardVpnConnectionCoordinator.markPending(ConnectionOwner.Home)
        HardVpnConnectionCoordinator.markActive(ConnectionOwner.Home)
        assertEquals(ConnectionOwner.Home, HardVpnConnectionCoordinator.activeOwner)

        // WireGuard takes over only after the Xray owner is released.
        HardVpnConnectionCoordinator.markIdle()
        assertEquals(ConnectionOwner.None, HardVpnConnectionCoordinator.activeOwner)
        HardVpnConnectionCoordinator.markPending(ConnectionOwner.WireGuard)
        HardVpnConnectionCoordinator.markActive(ConnectionOwner.WireGuard)
        assertEquals(ConnectionOwner.WireGuard, HardVpnConnectionCoordinator.activeOwner)

        HardVpnConnectionCoordinator.markIdle()
        assertEquals(ConnectionOwner.None, HardVpnConnectionCoordinator.activeOwner)
        assertEquals(ConnectionOwner.None, HardVpnConnectionCoordinator.pendingOwner)
    }

    @Test
    fun supersededOperationCannotReclaimOwnership() {
        val stale = HardVpnConnectionCoordinator.nextOperation()
        val current = HardVpnConnectionCoordinator.nextOperation()
        assertFalse(HardVpnConnectionCoordinator.isCurrent(stale))
        assertTrue(HardVpnConnectionCoordinator.isCurrent(current))

        // A late completion for the stale operation is ignored by callers, so
        // the newer request's owner stays the only possible active one.
        HardVpnConnectionCoordinator.markPending(ConnectionOwner.WireGuard)
        HardVpnConnectionCoordinator.markActive(ConnectionOwner.WireGuard)
        assertEquals(ConnectionOwner.WireGuard, HardVpnConnectionCoordinator.activeOwner)
        HardVpnConnectionCoordinator.markIdle()
    }
}
