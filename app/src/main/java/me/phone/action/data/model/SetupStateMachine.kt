package me.phone.action.data.model

/**
 * Pure state transitions for the 6-step persistent setup wizard.
 * Steps: 0 Welcome, 1 AI, 2 Permissions, 3 Voice, 4 Phone Control, 5 Review.
 */
object SetupStateMachine {
    const val MIN_STEP = 0
    const val MAX_STEP = 5
    const val STEP_COUNT = 6

    fun goToStep(progress: SetupProgress, targetStep: Int): SetupProgress {
        val clamped = targetStep.coerceIn(MIN_STEP, MAX_STEP)
        return progress.copy(currentStep = clamped, visitedSteps = progress.visitedSteps + clamped)
    }

    fun markStepDone(progress: SetupProgress, step: Int, done: Boolean = true, skipped: Boolean = false): SetupProgress {
        val nextStep = (step + 1).coerceIn(MIN_STEP, MAX_STEP)
        val visited = progress.visitedSteps + step + nextStep
        return when (step) {
            0 -> progress.copy(welcomeDone = done, currentStep = nextStep, visitedSteps = visited)
            1 -> progress.copy(aiStepDone = done, aiSkipped = skipped, currentStep = nextStep, visitedSteps = visited)
            2 -> progress.copy(permissionsStepDone = done, currentStep = nextStep, visitedSteps = visited)
            3 -> progress.copy(voiceStepDone = done, currentStep = nextStep, visitedSteps = visited)
            4 -> progress.copy(controlStepDone = done, currentStep = nextStep, visitedSteps = visited)
            else -> progress.copy(visitedSteps = progress.visitedSteps + step)
        }
    }

    fun complete(progress: SetupProgress): SetupProgress = progress.copy(
        completed = true,
        welcomeDone = true,
        aiStepDone = true,
        permissionsStepDone = true,
        voiceStepDone = true,
        controlStepDone = true
    )

    fun reset(): SetupProgress = SetupProgress()
}
