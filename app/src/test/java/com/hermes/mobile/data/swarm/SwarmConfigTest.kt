package com.hermes.mobile.data.swarm

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Swarm toggle must never promise a swarm the host cannot run: these
 * tests pin the probe parse (including WHY a probe failed), the decision that
 * turns it into "enable", "offer the one-time install", "restart first" or
 * "cannot verify", and the funnel gate that drops the directive.
 */
class SwarmConfigTest {

    private fun ready(restart: Boolean = false) = JSONObject(
        """
        {"ok":true,"available":true,"ready":true,"restart_required":$restart,
         "profiles":{"worker":"swarm","verifier":"default","synthesizer":"default",
                     "worker_exists":true,"missing":[]},
         "kanban_toolset":true,"dispatch_in_gateway":true,"toolsets":["kanban","file"]}
        """.trimIndent()
    )

    @Test fun parsesReadyPayload() {
        val probe = SwarmProbe.parse(200, ready())
        val status = probe.status!!
        assertEquals(SwarmProbeFailure.NONE, probe.failure)
        assertTrue(status.available)
        assertTrue(status.ready)
        assertTrue(status.live)
        assertTrue(status.dispatchInGateway)
        assertTrue(status.kanbanToolset)
        assertFalse(status.restartRequired)
        assertTrue(status.missingProfiles.isEmpty())
        assertEquals(SwarmDecision.ENABLE, SwarmSetup.onEnable(status))
    }

    @Test fun parsesMissingWorkerProfile() {
        val body = JSONObject(
            """
            {"ok":true,"available":true,"ready":false,
             "profiles":{"worker":"swarm","verifier":"default","synthesizer":"default",
                         "worker_exists":false,"missing":["swarm"]},
             "kanban_toolset":true,"dispatch_in_gateway":true}
            """.trimIndent()
        )
        val status = SwarmProbe.parse(200, body).status!!
        assertFalse(status.ready)
        assertFalse(status.live)
        assertEquals(listOf("swarm"), status.missingProfiles)
        assertEquals(SwarmDecision.INSTALL_PROMPT, SwarmSetup.onEnable(status))
        // The dialog names the exact missing piece, not a vague "something".
        assertTrue(SwarmSetup.installReason(status).contains("\"swarm\" worker profile"))
    }

    @Test fun namesTheToolsetAndDispatcherGaps() {
        val noToolset = SwarmStatus(
            available = true, ready = false, kanbanToolset = false, dispatchInGateway = true
        )
        assertTrue(SwarmSetup.installReason(noToolset).contains("kanban toolset"))

        val noDispatcher = SwarmStatus(
            available = true, ready = false, kanbanToolset = true, dispatchInGateway = false
        )
        assertTrue(SwarmSetup.installReason(noDispatcher).contains("dispatcher"))
    }

    @Test fun configuredButNotRestartedIsNeverEnabled() {
        // The gateway read dispatch_in_gateway at boot: a swarm created now
        // would sit undispatched forever. "ready" alone must NOT enable.
        val status = SwarmProbe.parse(200, ready(restart = true)).status!!
        assertTrue(status.ready)
        assertFalse(status.live)
        assertEquals(SwarmDecision.RESTART_REQUIRED, SwarmSetup.onEnable(status))
        assertTrue(SwarmSetup.restartReason().contains("restart"))
        assertTrue(SwarmSetup.installedMessage(SwarmProbe(status)).contains("restart"))
    }

    @Test fun probeFailureNamesTheRealFix() {
        // 404: the plugin predates the routes -> update the plugin.
        val noRoute = SwarmProbe.parse(404, null)
        assertEquals(SwarmProbeFailure.NO_ROUTE, noRoute.failure)
        assertNull(noRoute.status)
        assertTrue(SwarmSetup.unavailableReason(noRoute.failure).contains("plugin"))

        // 501: the agent has no profile management -> update the agent,
        // NOT the plugin (the old copy blamed the wrong component).
        val tooOld = SwarmProbe.parse(501, JSONObject("""{"ok":false,"error":"no profiles"}"""))
        assertEquals(SwarmProbeFailure.AGENT_TOO_OLD, tooOld.failure)
        val agentMsg = SwarmSetup.unavailableReason(tooOld.failure)
        assertTrue(agentMsg.contains("hermes update"))
        assertFalse(agentMsg.contains("plugin is older"))

        // Offline / unexpected status.
        assertEquals(SwarmProbeFailure.UNREACHABLE, SwarmProbe.parse(0, null).failure)
        assertTrue(SwarmSetup.unavailableReason(SwarmProbeFailure.UNREACHABLE).contains("connection"))

        assertEquals(SwarmDecision.UNSUPPORTED, SwarmSetup.onEnable(null))
    }

    @Test fun malformedSuccessBodyIsUsableFailure() {
        // 200 with ok=false is not a status; it must not read as "ready".
        assertNull(SwarmStatus.parse(200, JSONObject("""{"ok":false}""")))
        assertEquals(SwarmProbeFailure.UNREACHABLE, SwarmProbe.parse(200, JSONObject("""{"ok":false}""")).failure)
    }

    @Test fun funnelGateDropsDirectiveWhenHostIsKnownDead() {
        // Session pref ON + never probed: the user asked for it, allow.
        assertTrue(SwarmGate.shouldSendSwarm(prefEnabled = true, hostLive = null))
        // Probe said the host is live.
        assertTrue(SwarmGate.shouldSendSwarm(prefEnabled = true, hostLive = true))
        // Probe said the host lost its swarm configuration (profile deleted,
        // dispatcher off, old agent): the directive must NOT ride the run.
        assertFalse(SwarmGate.shouldSendSwarm(prefEnabled = true, hostLive = false))
        // Toggle off is off regardless of the host.
        assertFalse(SwarmGate.shouldSendSwarm(prefEnabled = false, hostLive = true))
    }

    @Test fun unauthorizedAndServerErrorNameTheRealFix() {
        // 401: the gateway has no usable key -> re-pair, not "check connection".
        val unauthorized = SwarmProbe.parse(401, JSONObject("""{"ok":false,"error":"unauthorized"}"""))
        assertEquals(SwarmProbeFailure.UNAUTHORIZED, unauthorized.failure)
        assertTrue(SwarmSetup.unavailableReason(unauthorized.failure).contains("Re-pair"))

        // 5xx: the install ran and failed -> show the plugin's own reason.
        val failed = SwarmProbe.parse(
            500, JSONObject("""{"ok":false,"error":"Could not install the Swarm configuration: disk full"}""")
        )
        assertEquals(SwarmProbeFailure.SERVER_ERROR, failed.failure)
        val msg = SwarmSetup.unavailableReason(failed.failure, failed.serverError)
        assertTrue(msg.contains("disk full"))
    }

    @Test fun gateMappingSeparatesUnknownFromKnownDead() {
        // Never probed -> unknown: the user's choice stands.
        assertNull(SwarmGate.hostLiveFor(null))
        // Old plugin / offline -> unknown, not dead.
        assertNull(SwarmGate.hostLiveFor(SwarmProbe.parse(404, null)))
        assertNull(SwarmGate.hostLiveFor(SwarmProbe.UNKNOWN))
        // 501: no profile management at all -> the dispatcher cannot spawn the
        // worker profile, so this is KNOWN dead even though no status came back.
        assertEquals(
            false,
            SwarmGate.hostLiveFor(SwarmProbe.parse(501, JSONObject("""{"ok":false}"""))),
        )
        // A parsed status always wins.
        assertEquals(true, SwarmGate.hostLiveFor(SwarmProbe.parse(200, ready())))
        assertEquals(false, SwarmGate.hostLiveFor(SwarmProbe.parse(200, ready(restart = true))))
    }

    @Test fun installedMessageReportsFailureHonestly() {
        assertTrue(SwarmSetup.installedMessage(null).contains("did not finish"))
        val partial = SwarmProbe(
            SwarmStatus(available = true, ready = false, missingProfiles = listOf("swarm"))
        )
        assertTrue(SwarmSetup.installedMessage(partial).contains("did not finish"))
    }
}
