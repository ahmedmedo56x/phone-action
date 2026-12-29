package me.phone.action

import me.phone.action.data.model.SetupProgress
import me.phone.action.data.model.SetupStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupStateMachineTest {

    @Test
    fun `initial state starts at step zero and incomplete`() {
        val s = SetupStateMachine.reset()
        assertEquals(0, s.currentStep)
        assertFalse(s.completed)
        assertFalse(s.welcomeDone)
    }

    @Test
    fun `step navigation clamps to 0 through 5 and tracks visited steps`() {
        var s = SetupProgress()
        s = SetupStateMachine.goToStep(s, -3)
        assertEquals(0, s.currentStep)
        s = SetupStateMachine.goToStep(s, 99)
        assertEquals(5, s.currentStep)
        assertEquals(setOf(0, 5), s.visitedSteps)
    }

    @Test
    fun `completing each step advances and persists flags`() {
        var s = SetupProgress()
        s = SetupStateMachine.markStepDone(s, 0)
        assertTrue(s.welcomeDone)
        assertEquals(1, s.currentStep)

        s = SetupStateMachine.markStepDone(s, 1, done = true, skipped = true)
        assertTrue(s.aiStepDone)
        assertTrue(s.aiSkipped)
        assertEquals(2, s.currentStep)

        s = SetupStateMachine.markStepDone(s, 2)
        s = SetupStateMachine.markStepDone(s, 3)
        s = SetupStateMachine.markStepDone(s, 4)
        assertTrue(s.permissionsStepDone)
        assertTrue(s.voiceStepDone)
        assertTrue(s.controlStepDone)
        assertEquals(5, s.currentStep)
    }

    @Test
    fun `completing step 5 does not advance past review`() {
        val s = SetupStateMachine.markStepDone(SetupProgress(currentStep = 5), 5)
        assertEquals(5, s.currentStep)
    }

    @Test
    fun `complete marks all steps done and reset clears everything`() {
        val done = SetupStateMachine.complete(SetupProgress())
        assertTrue(done.completed)
        assertTrue(done.welcomeDone)
        assertTrue(done.controlStepDone)
        val reset = SetupStateMachine.reset()
        assertFalse(reset.completed)
        assertFalse(reset.welcomeDone)
    }
}
