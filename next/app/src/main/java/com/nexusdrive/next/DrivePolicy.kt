// SPDX-License-Identifier: AGPL-3.0-only
package com.nexusdrive.next

import com.carlink.core.core.Engine
import com.carlink.core.core.LinkProblem
import com.carlink.core.core.LinkStage
import com.carlink.core.core.LinkState
import com.carlink.core.core.PhoneKind
import com.carlink.core.core.Transport

/** Only phones that are still bonded are passed in. The radio's own list stays on the radio. */
data class Mobile(val id: String, val label: String, val kind: PhoneKind, val present: Boolean)

enum class Radio { CHECKING, ANDROID, STEREO, UNREACHABLE, UNVERIFIED, RESTRICTED, OFF, MISSING }
sealed interface NextStep {
    data object Access : NextStep
    data object Probe : NextStep
    data object EnableBluetooth : NextStep
    data object NoRadio : NextStep
    data object NoModule : NextStep
    data object Restricted : NextStep
    data object Unverified : NextStep
    data object Pair : NextStep
    data object Choose : NextStep
    data object FollowSession : NextStep
    /** An addressless request is permitted only for a detected, supported radio module. */
    data class Ready(val mobile: Mobile?, val automatic: Boolean) : NextStep
}

object DrivePolicy {
    fun decide(
        hasAccess: Boolean, radio: Radio, phones: List<Mobile>, last: String?,
        automatic: Boolean, paused: Boolean, stage: LinkStage
    ): NextStep {
        if (stage != LinkStage.IDLE) return NextStep.FollowSession
        if (!hasAccess) return NextStep.Access
        val start = automatic && !paused
        when (radio) {
            Radio.CHECKING -> return NextStep.Probe
            Radio.OFF -> return NextStep.EnableBluetooth
            Radio.MISSING -> return NextStep.NoRadio
            Radio.UNREACHABLE -> return NextStep.NoModule
            Radio.RESTRICTED -> return NextStep.Restricted
            Radio.UNVERIFIED -> return NextStep.Unverified
            Radio.STEREO -> return NextStep.Ready(null, start)
            Radio.ANDROID -> Unit
        }
        val candidates = phones.filter { it.kind != PhoneKind.IPHONE }.distinctBy { it.id.uppercase() }
        if (candidates.isEmpty()) return NextStep.Pair
        val present = candidates.filter { it.present }
        val pool = present.ifEmpty { candidates }
        val known = pool.firstOrNull { it.id.equals(last, ignoreCase = true) }
        val pick = known ?: pool.singleOrNull() ?: return NextStep.Choose
        // No blind probes of an unclassified peripheral or all of last week's contacts.
        val certain = known != null || (pick.present && pick.kind == PhoneKind.ANDROID)
        return NextStep.Ready(pick, start && certain)
    }

    fun successfulPhone(state: LinkState): String? =
        state.phoneAddress?.takeIf {
            it.isNotBlank() && state.engine == Engine.ANDROID_AUTO &&
                state.transport == Transport.WIRELESS && state.stage == LinkStage.CONNECTED
        }
}

/** The core owns handshake retries. UI redraws, repeated ACLs and Activity re-creation
 * must never create an extra attempt. A user tap can still request a retry. */
class LaunchGate {
    private var claimed: String? = null
    private var ended: Long? = null
    private var wasActive = false
    private var failureAt: Long? = null

    /** A later, genuinely new arrival can recover a terminal loss without the driver
     * touching Retry. Never turn an SDP burst, a refusal or an old notification into a retry. */
    fun acceptReturn(link: LinkState, phone: String?, now: Long): Boolean {
        val failed = failureAt ?: return false
        if (now - failed < 60_000 || link.stage != LinkStage.FAILED ||
            phone == null || !phone.equals(link.phoneAddress, true) ||
            link.problem !in setOf(LinkProblem.PHONE_DID_NOT_ANSWER, LinkProblem.BLUETOOTH,
                LinkProblem.PHONE_NEVER_REACHED_CAR, LinkProblem.LINK_TOO_WEAK)) return false
        failureAt = now
        return true
    }

    fun observe(stage: LinkStage, now: Long) {
        if (stage != LinkStage.FAILED) failureAt = null
        else if (failureAt == null) failureAt = now
        if (stage == LinkStage.IDLE && wasActive) {
            ended = now
            claimed = null
        }
        wasActive = stage != LinkStage.IDLE
    }

    fun take(step: NextStep, now: Long): Boolean {
        if (step !is NextStep.Ready || !step.automatic || wasActive) return false
        if (ended?.let { now - it < 30_000 } == true) return false
        val key = step.mobile?.id?.uppercase() ?: "stereo"
        if (claimed == key) return false
        claimed = key
        return true
    }

    fun newDrive() { if (!wasActive) { claimed = null; ended = null } }
}
