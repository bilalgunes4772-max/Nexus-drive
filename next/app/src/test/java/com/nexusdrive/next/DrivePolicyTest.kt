// SPDX-License-Identifier: AGPL-3.0-only
package com.nexusdrive.next

import com.carlink.core.core.*
import org.junit.Assert.*
import org.junit.Test

class DrivePolicyTest {
    private val a = Mobile("a", "Xiaomi", PhoneKind.ANDROID, true)
    private val b = a.copy(id = "b")
    private fun pick(list: List<Mobile> = listOf(a), last: String? = null, radio: Radio = Radio.ANDROID,
                     stage: LinkStage = LinkStage.IDLE, enabled: Boolean = true, pause: Boolean = false,
                     permissions: Boolean = true) =
        DrivePolicy.decide(permissions, radio, list, last, enabled, pause, stage)

    @Test fun activeSessionCannotBePreempted() {
        for (stage in LinkStage.entries.filterNot { it == LinkStage.IDLE })
            assertEquals(NextStep.FollowSession, pick(stage = stage))
    }
    @Test fun missingPermissionComesBeforeHardware() =
        assertEquals(NextStep.Access, pick(permissions = false, radio = Radio.MISSING))
    @Test fun coldStereoWaits() = assertEquals(NextStep.Probe, pick(radio = Radio.CHECKING))
    @Test fun missingRadioDoesNotSpin() = assertEquals(NextStep.NoRadio, pick(radio = Radio.MISSING))
    @Test fun unknownModuleIsNotBlindlyProbed() = assertEquals(NextStep.NoModule, pick(radio = Radio.UNREACHABLE))
    @Test fun radioOffIsActionable() = assertEquals(NextStep.EnableBluetooth, pick(radio = Radio.OFF))
    @Test fun moduleChooseByStereo() = assertEquals(NextStep.Ready(null, true), pick(emptyList(), radio = Radio.STEREO))
    @Test fun pausedModuleStaysPaused() =
        assertEquals(NextStep.Ready(null, false), pick(emptyList(), radio = Radio.STEREO, pause = true))
    @Test fun noHistoricPhoneAfterUnpair() = assertEquals(NextStep.Pair, pick(emptyList(), "a"))
    @Test fun noIphone() = assertEquals(NextStep.Pair, pick(listOf(a.copy(kind = PhoneKind.IPHONE)), "a"))
    @Test fun unclassifiedNeedsTap() =
        assertFalse((pick(listOf(a.copy(kind = PhoneKind.UNKNOWN))) as NextStep.Ready).automatic)
    @Test fun absentUnprovenNeedsTap() =
        assertFalse((pick(listOf(a.copy(present = false))) as NextStep.Ready).automatic)
    @Test fun oneLiveAndroid() = assertEquals(NextStep.Ready(a, true), pick())
    @Test fun noRaceWithTwoPhones() = assertEquals(NextStep.Choose, pick(listOf(a, b)))
    @Test fun sameNameUsesLastSuccessfulId() = assertEquals(NextStep.Ready(b, true), pick(listOf(a, b), "B"))
    @Test fun presentWinsOverSleeping() = assertEquals(NextStep.Ready(b, true), pick(listOf(a.copy(present = false), b), "a"))
    @Test fun rememberedBondedPhoneMayBeWoken() {
        val asleep = a.copy(present = false)
        assertEquals(NextStep.Ready(asleep, true), pick(listOf(asleep), "a"))
    }
    @Test fun autoOffMeansManual() = assertEquals(NextStep.Ready(a, false), pick(enabled = false))
    @Test fun pauseSurvivesFreshBluetooth() = assertEquals(NextStep.Ready(a, false), pick(pause = true))
    @Test fun repeatedRadioEventsOneRequest() {
        val gate = LaunchGate()
        assertTrue(gate.take(pick(), 10))
        repeat(50) { assertFalse(gate.take(pick(), 20L + it)) }
        gate.observe(LinkStage.CONNECTING, 120)
        assertFalse(gate.take(pick(listOf(b)), 121))
    }
    @Test fun noLoopAfterReturningFromProjection() {
        val gate = LaunchGate()
        gate.observe(LinkStage.CONNECTED, 50)
        gate.observe(LinkStage.IDLE, 100)
        assertFalse(gate.take(pick(), 101))
        assertTrue(gate.take(pick(), 30_101))
    }
    @Test fun onlyWirelessAndroidWithPictureIsLearned() {
        val link = LinkState(LinkStage.CONNECTED, Engine.ANDROID_AUTO, Transport.WIRELESS, phoneAddress = "A")
        for (s in LinkStage.entries.filterNot { it == LinkStage.CONNECTED })
            assertNull(DrivePolicy.successfulPhone(link.copy(stage = s)))
        assertNull(DrivePolicy.successfulPhone(link.copy(transport = Transport.USB)))
        assertNull(DrivePolicy.successfulPhone(link.copy(engine = Engine.CARPLAY)))
        assertEquals("A", DrivePolicy.successfulPhone(link))
    }
    @Test fun startingProjectionDoesNotClaimSuccess() {
        val panel = Status.panel(NextStep.FollowSession, LinkState(LinkStage.CONNECTING, step = 4), null, false, false)
        assertEquals(Action.STOP, panel.action)
        assertEquals(4, panel.progress)
        assertEquals("Görüntü bekleniyor", panel.title)
    }
    @Test fun everyFailureHasActionAndNoCredentialForm() {
        for (problem in LinkProblem.entries) {
            val panel = Status.panel(NextStep.FollowSession, LinkState(LinkStage.FAILED, problem = problem), null, false, false)
            assertNotNull(panel.action)
            assertFalse(panel.hint.contains("şifre", ignoreCase = true))
        }
    }
    @Test fun freshArrivalRecoversLossOnce() {
        val gate = LaunchGate()
        val state = LinkState(LinkStage.FAILED, phoneAddress = "a", problem = LinkProblem.PHONE_DID_NOT_ANSWER)
        gate.observe(state.stage, 10)
        assertFalse(gate.acceptReturn(state, "a", 15))
        assertFalse(gate.acceptReturn(state, "b", 70_000))
        assertTrue(gate.acceptReturn(state, "A", 70_000))
        assertFalse(gate.acceptReturn(state, "A", 70_001))
    }
    @Test fun refusalAndWrongTypeAreNotTransient() {
        val gate = LaunchGate()
        gate.observe(LinkStage.FAILED, 10)
        for (problem in listOf(LinkProblem.PHONE_REFUSED_WIFI, LinkProblem.WRONG_PHONE_TYPE, LinkProblem.PERMISSIONS)) {
            val state = LinkState(LinkStage.FAILED, phoneAddress = "a", problem = problem)
            assertFalse(gate.acceptReturn(state, "a", 90_000))
        }
    }
}
