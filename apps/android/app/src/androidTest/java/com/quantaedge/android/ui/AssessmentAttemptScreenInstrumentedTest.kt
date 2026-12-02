package com.quantaedge.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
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

    private fun question(number: Int, answer: String = "", deleted: Boolean = false): JSONObject {
        val options = JSONArray().apply {
            put(JSONObject().put("key", "A").put("label", "Option A for question $number"))
            put(JSONObject().put("key", "B").put("label", "Option B for question $number"))
            put(JSONObject().put("key", "C").put("label", "Option C for question $number"))
            put(JSONObject().put("key", "D").put("label", "Option D for question $number"))
            if (!deleted) put(JSONObject().put("key", "E").put("label", "Not Attempted (E)").put("notAttempted", true))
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
            .put("answer", if (deleted) "" else answer)
            .put("answerStatus", if (deleted) "DELETED" else "NOT_ANSWERED")
            .put("isDeletedQuestion", deleted)
            .put("maxMarks", 1)
            .put("section_code", section)
            .put("section_result_policy", if (section == "LANGUAGE_QUALIFYING") "QUALIFYING_ONLY" else "SCORED")
            .put("topic", section)
            .put("topic_tags", JSONArray().put(section))
    }

    private fun attempt(
        status: String = "IN_PROGRESS",
        released: Boolean = false,
        storedAnswers: Map<Int, String> = emptyMap(),
        deletedQuestionNumbers: Set<Int> = emptySet()
    ): JSONObject {
        val questions = JSONArray()
        repeat(150) { zeroBased ->
            val number = zeroBased + 1
            val answer = storedAnswers[number].orEmpty()
            val deleted = number in deletedQuestionNumbers
            val item = question(number, answer, deleted)
            if (released) {
                val isE = !deleted && answer == "E"
                val isBlank = !deleted && answer.isBlank()
                val isCorrect = !deleted && answer == "A"
                val isIncorrect = !deleted && answer.isNotBlank() && !isE && !isCorrect
                item.put("isNotAttempted", isE)
                item.put("isBlank", isBlank)
                when {
                    isCorrect -> item.put("isCorrect", true)
                    isIncorrect -> item.put("isCorrect", false)
                    else -> item.put("isCorrect", JSONObject.NULL)
                }
                item.put("awardedMarks", when {
                    isCorrect -> 1
                    isE -> 0
                    isBlank || isIncorrect -> -0.333333333333
                    else -> 0
                })
                item.put("penaltyMarks", if (isBlank || isIncorrect) 0.333333333333 else 0)
                if (!deleted) {
                    item.put("correctAnswer", JSONObject().put("kind", "OPTION").put("value", "A"))
                    item.put("explanation", "The approved QA explanation for question $number.")
                } else {
                    item.put("answerStatus", "DELETED")
                }
            }
            questions.put(item)
        }
        return JSONObject()
            .put("attempt_id", 8001)
            .put("assessment_id", 501)
            .put("course_id", 101)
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
            .put("max_score", 120)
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
    fun deletedQuestionIsVisibleReadOnlyAndNextNavigationStillWorks() {
        val harness = Harness(mutableStateMapOf(), mutableStateMapOf())
        render(attempt(deletedQuestionNumbers = setOf(31)), harness)

        composeRule.onNodeWithContentDescription("Question 31, deleted, read only")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("Question 31 of 150").assertIsDisplayed()
        composeRule.onNodeWithText("DELETED · This question and its original options are read-only.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("QA assessment question 31. Choose one option.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Option A for question 31").assertIsDisplayed()
        composeRule.onNodeWithText("Option D for question 31").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Not Attempted (E)").fetchSemanticsNodes().isEmpty())
        assertTrue(harness.answers["10031"].isNullOrBlank())
        assertTrue(harness.savedAnswers["10031"].isNullOrBlank())

        // The deleted item remains a normal point in the navigator; moving forward
        // selects the next source question without creating an answer for question 31.
        composeRule.onNodeWithContentDescription("Question 32, unanswered")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("Question 32 of 150").assertIsDisplayed()
        assertTrue(harness.answers["10031"].isNullOrBlank())
        assertTrue(harness.savedAnswers["10031"].isNullOrBlank())
        assertEquals(0, harness.submitCount)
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
        assertEquals(0, harness.submitCount)

        composeRule.onNodeWithText("Submit test").performClick()
        composeRule.onNodeWithText("Submit now").performClick()
        assertEquals(1, harness.submitCount)
    }

    @Test
    fun releasedScreenClearlyDistinguishesEFromBlankAndIncorrectResponses() {
        val stored = mapOf(1 to "E", 2 to "A", 4 to "B")
        val harness = Harness(
            mutableStateMapOf("10001" to "E", "10002" to "A", "10004" to "B"),
            mutableStateMapOf()
        )
        render(attempt(status = "RELEASED", released = true, storedAnswers = stored), harness)

        composeRule.onNodeWithText("E selected · zero marks, no penalty", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Question 3, unanswered")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("Blank · one-third penalty", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Question 4, answered")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("Result: Incorrect", substring = true).performScrollTo().assertIsDisplayed()

        assertEquals(0, harness.submitCount)
        assertTrue("Reviewing a released result must not write new official attempt answers.", harness.savedAnswers.isEmpty())
    }
}
