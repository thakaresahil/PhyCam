package dev.phycam.core.coach

import dev.phycam.core.coach.Joint.LEFT_ELBOW_JOINT
import dev.phycam.core.coach.Joint.LEFT_HIP_JOINT
import dev.phycam.core.coach.Joint.LEFT_KNEE_JOINT
import dev.phycam.core.coach.Joint.LEFT_SHOULDER_JOINT
import dev.phycam.core.coach.Joint.RIGHT_ELBOW_JOINT
import dev.phycam.core.coach.Joint.RIGHT_HIP_JOINT
import dev.phycam.core.coach.Joint.RIGHT_KNEE_JOINT
import dev.phycam.core.coach.Joint.RIGHT_SHOULDER_JOINT

/**
 * What to say to the subject, from their own left and right.
 * shortcut: English only; move to string resources when a second language is added.
 */
fun Correction.phrase(): String {
    val open = deltaDegrees > 0
    return when (joint) {
        LEFT_ELBOW_JOINT -> if (open) "Straighten your left arm" else "Bend your left arm"
        RIGHT_ELBOW_JOINT -> if (open) "Straighten your right arm" else "Bend your right arm"
        LEFT_SHOULDER_JOINT -> if (open) "Lift your left arm" else "Lower your left arm"
        RIGHT_SHOULDER_JOINT -> if (open) "Lift your right arm" else "Lower your right arm"
        LEFT_HIP_JOINT, RIGHT_HIP_JOINT -> if (open) "Stand up straighter" else "Lean forward a little"
        LEFT_KNEE_JOINT -> if (open) "Straighten your left knee" else "Bend your left knee"
        RIGHT_KNEE_JOINT -> if (open) "Straighten your right knee" else "Bend your right knee"
    }
}

const val STEP_BACK = "Step back so your whole body is in the frame"
