package com.quantaedge.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssessmentAttemptScreenInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    private data class Harness(
        val answers: MutableMap<String, String>,
        val savedAnswers: MutableMap<String, String>,
        var submitCount: Int = 0
    )

    private fun question(number: Int, answer: String = ""): JSONObject {
        val options = JSONArray().apply {
            put(JSONObject().put("key", "A").put("label", "Option A for question $number"))
            put(JSONObject().put("key", "B").put("label", "Option B for question $number"))
            put(JSONObject().put("key", "C").put("label", "Option C for question $number"))
            put(JSONObject().put("key", "D").put("label", "Option D for question $number"))
            put(JSONObject().put("key", "E").put("label", "Not Attempted (E)").put("notAttempted", true))
        }
        val section = when {
            number <= 30 -> "LANGUAGE_QUALIFYING"
            number <= 70 -> "GENERAL_STUDIES"
            else -> "COMPUTER_SCIENCE"
        }
        return JSONObject()
            .put("attemptQuestionId", 10_000 + number)
            .put("answerId", 20_000 + number)
            .put("sequence_no", number)
            .put("question_type", "MCQ")
            .put("prompt", "QA assessment question $number. Choose one option.")
            .put("options", options)
            .put("answer", answer)
            .put("maxMarks", 1)
            .put("section_code", section)
            .put("section_result_policy", if (section == "LANGUAGE_QUALIFYING") "QUALIFYING_ONLY" else "SCORED")
            .put("topic", section)
            .put("topic_tags", JSONArray().put(section))
    }

    private fun attempt(
        status: String = "IN_PROGRESS",
        released: Boolean = false,
        storedAnswers: Map<Int, String> = emptyMap()
    ): JSONObject {
        val questions = JSONArray()
        repeat(150) { zeroBased ->
            val number = zeroBased + 1
            val answer = storedAnswers[number].orEmpty()
            val item = question(number, answer)
            if (released) {
                val isE = answer == "E"
                val isBlank = answer.isBlank()
                item.put("isNotAttempted", isE)
                item.put("isBlank", isBlank)
                if (number == 2 && answer == "A") item.put("isCorrect", true)
                else if (number == 4 && answer == "B") item.put("isCorrect", false)
                else if (isE || isBlank) item.put("isCorrect", JSONObject.NULL)
                else item.put("isCorrect", false)
                item.put("awardedMarks", when {
                    number == 2 && answer == "A" -> 1
                    isE -> 0
                    isBlank || (number == 4 && answer == "B") -> -0.333333333333
                    else -> 0
                })
                item.put("penaltyMarks", if (isBlank || (number == 4 && answer == "B")) 0.333333333333 else 0)
                item.put("correctAnswer", JSONObject().put("kind", "OPTION").put("value", "A"))
                item.put("explanation", "The approved QA explanation for question $number.")
            }
            questions.put(item)
        }
        return JSONObject()
            .put("attempt_id", 8001)
            .put("assessment_id", 501)
            .put("course_id", if (released) 0 else 101)
            .put("attempt_number", 1)
            .put("status", status)
            .put("resultReleased", released)
            .put("offlinePendingSync", false)
            .put("offlineMode", false)
            .put("started_at", OffsetDateTime.now(ZoneOffset.UTC).toString())
            .put("deadline_at", OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(150).toString())
            .put("assessment_title", "BPSC TRE-4.0 Mock Test 01")
            .put("subject_name", "BPSC TRE")
            .put("question_count", 150)
            .put("max_score", 150)
            .put("scoring_policy_code", "BPSC_TRE_4_2026")
            .put("scoring_policy_version", 1)
            .put("questions", questions)
    }

    private fun render(
        attempt: JSONObject,
        harness: Harness
    ) {
        composeRule.setContent {
            MaterialTheme {
                AssessmentAttemptScreen(
                    attempt = attempt,
                    answers = harness.answers,
                    feedbacks = mutableStateMapOf(),
                    certificateEligibility = emptyMap(),
                    language = "en",
                    busy = false,
                    onIssueCertificate = {},
                    onDownloadCertificate = { _, _ -> },
                    onAnswerChange = { questionId, answer -> harness.answers[questionId] = answer },
                    onSave = { question, answer, afterSave ->
                        val id = question.longAny("attemptQuestionId", "attempt_question_id").toString()
                        harness.answers[id] = answer
                        harness.savedAnswers[id] = answer
                        afterSave()
                    },
                    onSubmit = { harness.submitCount++ },
                    onRefresh = {}
                )
            }
        }
    }

    @Test
    fun realScreenLetsLearnerSelectEAutosaveBeforeNavigationAndReachQuestion150() {
        val harness = Harness(mutableStateMapOf(), mutableStateMapOf())
        render(attempt(), harness)

        composeRule.onNodeWithText("Question 1 of 150").assertIsDisplayed()
        composeRule.onNodeWithText("Not Attempted (E)").performClick()
        assertEquals("E", harness.answers["10001"])

        // Moving away must flush the selected response before showing the next question.
        composeRule.onNodeWithContentDescription("Question 2, unanswered")
            .performScrollTo().performClick()
        assertEquals("E", harness.savedAnswers["10001"])
        composeRule.onNodeWithText("Question 2 of 150").assertIsDisplayed()

        // The real horizontal navigator must expose its far end on a compact device.
        composeRule.onNodeWithContentDescription("Question 150, unanswered")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("Question 150 of 150").assertIsDisplayed()
        assertTrue(harness.submitCount == 0)
    }

    @Test
    fun explicitSubmitControlCallsTheSubmissionActionOnlyAfterLearnerConfirmation() {
        val harness = Harness(mutableStateMapOf(), mutableStateMapOf())
        render(attempt(), harness)

        assertEquals(0, harness.submitCount)
        composeRule.onNodeWithText("Submit test").performClick()
        composeRule.onNodeWithText("Submit this test?").assertIsDisplayed()
        assertEquals(0, harness.submitCount)

        composeRule.onNodeWithText("Continue test").performClick()
        assertEquals(0, harness.submitCount, "The learner must be able to cancel and continue the attempt.")

        composeRule.onNodeWithText("Submit test").performClick()
        composeRule.onNodeWithText("Submit now").performClick()
        assertEquals(1, harness.submitCount, "Only explicit confirmation may submit the attempt.")
    }

    @Test
    fun releasedScreenClearlyDistinguishesEFromBlankAndIncorrectResponses() {
        val stored = mapOf(1 to "E", 2 to "A", 4 to "B")
        val harness = Harness(
            mutableStateMapOf("10001" to "E", "10002" to "A", "10004" to "B"),
            mutableStateMapOf()
        )
        render(attempt(status = "RELEASED", released = true, storedAnswers = stored), harness)

        composeRule.onNodeWithText("E selected · zero marks, no penalty").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Question 3, unanswered")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("Blank · one-third penalty").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Question 4, answered")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("Incorrect").performScrollTo().assertIsDisplayed()

        assertEquals(0, harness.submitCount)
        assertTrue(harness.savedAnswers.isEmpty(),
            "Reviewing a released result must not write new official attempt answers.")
    }
}
