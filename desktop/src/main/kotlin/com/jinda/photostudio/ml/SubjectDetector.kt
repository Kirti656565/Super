package com.jinda.photostudio.ml

import com.jinda.photostudio.engine.SubjectGuess
import com.jinda.photostudio.engine.SubjectMap

/** Subject detection for cut-outs and the Subject mask. Pure Kotlin (no model download); see [SubjectGuess]. */
object SubjectDetector {
    fun detect(argb: IntArray, w: Int, h: Int): SubjectMap? = SubjectGuess.estimate(argb, w, h)
}
