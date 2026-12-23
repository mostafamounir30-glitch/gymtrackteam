package com.example.gymtrack.workout.presentation

import com.example.gymtrack.activeworkout.presentation.MAX_EXERCISE_NAME_LENGTH
import com.example.gymtrack.activeworkout.presentation.MAX_SETS_PER_EXERCISE
import com.example.gymtrack.workout.ExerciseFormValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ExerciseFormValidatorTest {

    private fun validate(name: String = "Squat", sets: String = "3", reps: String = "10", weight: String = "") =
        ExerciseFormValidator.validate(name, sets, reps, weight)

    @Test
    fun validInputProducesATrimmedDraft() {
        val result = validate(name = "  Bench Press  ", sets = "4", reps = "8", weight = "60")

        assertFalse(result.errors.hasErrors)
        assertEquals("Bench Press", result.draft!!.name)
        assertEquals(4, result.draft!!.sets)
        assertEquals(8, result.draft!!.reps)
        assertEquals(60.0, result.draft!!.weightKg!!, 0.0)
    }

    @Test
    fun weightIsOptional() {
        assertNull(validate(weight = "  ").draft!!.weightKg)
    }

    @Test
    fun weightAcceptsACommaAsDecimalSeparator() {
        assertEquals(62.5, validate(weight = "62,5").draft!!.weightKg!!, 0.0)
    }

    @Test
    fun blankNameIsRejected() {
        val result = validate(name = "   ")

        assertNotNull(result.errors.name)
        assertNull(result.draft)
    }

    @Test
    fun tooLongNameIsRejected() {
        assertNull(validate(name = "x".repeat(MAX_EXERCISE_NAME_LENGTH)).errors.name)
        assertNotNull(validate(name = "x".repeat(MAX_EXERCISE_NAME_LENGTH + 1)).errors.name)
    }

    @Test
    fun setsMustBeBetweenOneAndTheMaximum() {
        assertNotNull(validate(sets = "0").errors.sets)
        assertNull(validate(sets = "1").errors.sets)
        assertNull(validate(sets = "$MAX_SETS_PER_EXERCISE").errors.sets)
        assertNotNull(validate(sets = "${MAX_SETS_PER_EXERCISE + 1}").errors.sets)
        assertNotNull(validate(sets = "").errors.sets)
        assertNotNull(validate(sets = "abc").errors.sets)
    }

    @Test
    fun repsMustBeBetweenOneAnd999() {
        assertNotNull(validate(reps = "0").errors.reps)
        assertNull(validate(reps = "999").errors.reps)
        assertNotNull(validate(reps = "1000").errors.reps)
        assertNotNull(validate(reps = "").errors.reps)
    }

    @Test
    fun invalidWeightIsRejected() {
        assertNotNull(validate(weight = "abc").errors.weight)
        assertNotNull(validate(weight = "-5").errors.weight)
        assertNotNull(validate(weight = "10000").errors.weight)
        assertNull(validate(weight = "0").errors.weight)
    }

    @Test
    fun severalErrorsAreReportedAtOnce() {
        val result = validate(name = "", sets = "99", reps = "0", weight = "x")

        assertNull(result.draft)
        assertNotNull(result.errors.name)
        assertNotNull(result.errors.sets)
        assertNotNull(result.errors.reps)
        assertNotNull(result.errors.weight)
    }
}
