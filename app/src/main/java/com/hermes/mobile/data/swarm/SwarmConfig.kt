package com.hermes.mobile.data.swarm

import org.json.JSONObject

/**
 * Agent-side readiness for Kanban Swarm v1, parsed from the plugin's
 * `GET /api/mobile/kanban/swarm` payload.
 *
 * Swarm mode is a per-session chat toggle, but it only means something when
 * the host can actually run a swarm: a worker profile the dispatcher may
 * spawn, the `kanban` toolset on the api_server platform, and a LIVE
 * `kanban.dispatch_in_gateway`. The plugin reports all three; the app never
 * assumes them, because a card assigned to a missing profile is refused by
 * the dispatcher's spawn gate and auto-blocked after a couple of failures.
 */
data class SwarmStatus(
    /** The plugin answered: the swarm routes exist on this agent. */
    val available: Boolean,
    /** Profile + toolset + dispatcher are all in place. */
    val ready: Boolean,
    /** Worker profiles the installer still has to create. */
    val missingProfiles: List<String> = emptyList(),
    val dispatchInGateway: Boolean = false,
    val kanbanToolset: Boolean = false,
    /** `dispatch_in_gateway` changed, so the RUNNING gateway still has the old
     * value and would never dispatch a card created right now. */
    val restartRequired: Boolean = false,
) {
    /** True only when a swarm created this second would actually be picked up. */
    val live: Boolean get() = ready && !restartRequired

    companion object {
        /** Parse a probe/install response. `null` when the body is not a
         * success payload — the caller keeps the [SwarmProbeFailure] instead of
         * guessing why. */
        fun parse(httpStatus: Int, body: JSONObject?): SwarmStatus? {
            if (httpStatus != 200 || body == null || !body.optBoolean("ok", false)) return null
            val profiles = body.optJSONObject("profiles")
            val missing = buildList {
                val arr = profiles?.optJSONArray("missing") ?: return@buildList
                for (i in 0 until arr.length()) {
                    val name = arr.optString(i, "")
                    if (name.isNotBlank()) add(name)
                }
            }
            return SwarmStatus(
                available = body.optBoolean("available", true),
                ready = body.optBoolean("ready", false),
                missingProfiles = missing,
                dispatchInGateway = body.optBoolean("dispatch_in_gateway", false),
                kanbanToolset = body.optBoolean("kanban_toolset", false),
                restartRequired = body.optBoolean("restart_required", false),
            )
        }
    }
}

/** Why no usable status came back. Three very different fixes hide behind a
 * single "not available": update the plugin, update the agent, or reconnect. */
enum class SwarmProbeFailure {
    NONE,

    /** 404 — the plugin predates the swarm routes. */
    NO_ROUTE,

    /** 501 — the agent has no profile management to configure. */
    AGENT_TOO_OLD,

    /** 401 — the gateway has no usable API key (keyless, or the phone's key is wrong). */
    UNAUTHORIZED,

    /** 5xx — the install ran and failed; [SwarmProbe.serverError] says why. */
    SERVER_ERROR,

    /** No response / unexpected status: offline, gateway down. */
    UNREACHABLE,
}

/** One readiness probe: either a parsed [status] or the reason there is none. */
data class SwarmProbe(
    val status: SwarmStatus?,
    val failure: SwarmProbeFailure = SwarmProbeFailure.NONE,
    /** The plugin's own `error` text, when it sent one. */
    val serverError: String = "",
) {
    val ready: Boolean get() = status?.live == true

    companion object {
        val UNKNOWN = SwarmProbe(null, SwarmProbeFailure.UNREACHABLE)

        fun parse(httpStatus: Int, body: JSONObject?): SwarmProbe {
            val status = SwarmStatus.parse(httpStatus, body)
            if (status != null) return SwarmProbe(status, SwarmProbeFailure.NONE)
            val failure = when (httpStatus) {
                401, 403 -> SwarmProbeFailure.UNAUTHORIZED
                404 -> SwarmProbeFailure.NO_ROUTE
                501 -> SwarmProbeFailure.AGENT_TOO_OLD
                in 500..599 -> SwarmProbeFailure.SERVER_ERROR
                else -> SwarmProbeFailure.UNREACHABLE
            }
            val detail = body?.optString("error", "").orEmpty().trim()
            return SwarmProbe(null, failure, detail)
        }
    }
}

/** What a tap on the Swarm toggle should do, given agent readiness. */
enum class SwarmDecision {
    /** Host is swarm-ready and live — turn the toggle on. */
    ENABLE,

    /** Host is reachable but not configured — offer the one-time install. */
    INSTALL_PROMPT,

    /** Configured, but the running gateway predates the dispatcher flag:
     * a swarm created now would sit undispatched. Ask for a restart first. */
    RESTART_REQUIRED,

    /** Cannot verify the host (old plugin / old agent / offline) — explain, do not install. */
    UNSUPPORTED,
}

/**
 * The funnel-side gate: a turn carries the swarm directive only when the user
 * turned it on for that session AND the host has not been seen to be
 * not-live. Unknown (never probed) stays allowed: the user enabled the toggle
 * deliberately and the agent reports honestly if the CLI fails.
 *
 * Pure and JVM-tested (`SwarmConfigTest`), used by the API layer so retry,
 * queue drain and voice all inherit the same decision.
 */
object SwarmGate {
    fun shouldSendSwarm(prefEnabled: Boolean, hostLive: Boolean?): Boolean =
        prefEnabled && hostLive != false

    /** What the send funnel may cache from a probe: true = a swarm can run,
     * false = the host provably cannot, null = unknown (never probed / old
     * plugin / offline), where the user's own choice still stands.
     * An agent without profile management (501) provably cannot spawn the
     * worker profile, so it is false rather than unknown. */
    fun hostLiveFor(probe: SwarmProbe?): Boolean? = when {
        probe == null -> null
        probe.status != null -> probe.status.live
        probe.failure == SwarmProbeFailure.AGENT_TOO_OLD -> false
        else -> null
    }
}

/**
 * Pure decision core for the Swarm toggle — JVM-unit-tested in
 * `app/src/test/.../SwarmConfigTest.kt` so the UI stays a renderer.
 */
object SwarmSetup {

    /** First plugin release that serves the swarm routes. */
    const val MIN_PLUGIN_VERSION = "0.0.46"

    fun onEnable(status: SwarmStatus?): SwarmDecision = when {
        status == null || !status.available -> SwarmDecision.UNSUPPORTED
        status.live -> SwarmDecision.ENABLE
        status.ready && status.restartRequired -> SwarmDecision.RESTART_REQUIRED
        else -> SwarmDecision.INSTALL_PROMPT
    }

    /** One line naming exactly what the installer would add. */
    fun installReason(status: SwarmStatus?): String {
        if (status == null) return "Your agent's Swarm setup could not be checked."
        val missing = status.missingProfiles
        return when {
            missing.isNotEmpty() ->
                "Your agent has no \"${missing.joinToString(", ")}\" worker profile, so swarm cards could not run."
            !status.kanbanToolset ->
                "The kanban toolset is off for chat sessions, so your agent could not create swarm cards."
            !status.dispatchInGateway ->
                "The gateway dispatcher is off, so swarm cards would never be picked up."
            else -> "Swarm mode needs a one-time setup on your agent."
        }
    }

    /** Why the toggle cannot be used right now, naming the actual fix. */
    fun unavailableReason(failure: SwarmProbeFailure, detail: String = ""): String = when (failure) {
        SwarmProbeFailure.UNAUTHORIZED ->
            "Your gateway rejected the app's key, so Swarm can't be configured. " +
                "Re-pair the phone (scan the plugin's QR again), then try."
        SwarmProbeFailure.SERVER_ERROR ->
            "Your agent could not apply the Swarm setup" +
                (if (detail.isNotBlank()) ": $detail" else ".") +
                " Check the gateway log on your computer, then try again."
        SwarmProbeFailure.NO_ROUTE ->
            "Your hermes-mobile-plugin is older than $MIN_PLUGIN_VERSION, so it can't configure Swarm. " +
                "Update the plugin on your computer, then try again."
        SwarmProbeFailure.AGENT_TOO_OLD ->
            "Your Hermes Agent has no profile management, so Swarm can't be configured from the phone. " +
                "Run \"hermes update\" on your computer, then try again."
        else ->
            "Couldn't reach your agent to check Swarm setup — check the connection and try again."
    }

    /** Shown when the config changed but the running gateway still has the old flag. */
    fun restartReason(): String =
        "Swarm is configured, but your agent's gateway must restart before it dispatches cards. " +
            "Restart the gateway on your computer, then turn Swarm on."

    /** Post-install line: honest about a dispatcher that needs a restart. */
    fun installedMessage(probe: SwarmProbe?): String {
        val status = probe?.status
        return when {
            status == null -> "Swarm setup did not finish — check the connection and try again."
            status.live -> "Swarm ready — your agent will orchestrate real worker cards."
            status.ready && status.restartRequired -> restartReason()
            else -> "Swarm setup did not finish: " + installReason(status)
        }
    }
}
