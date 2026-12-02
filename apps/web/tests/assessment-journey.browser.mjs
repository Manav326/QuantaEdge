import assert from "node:assert/strict";
import { mkdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { pathToFileURL } from "node:url";
import { spawn, spawnSync } from "node:child_process";

const moduleDirectory = process.env.PLAYWRIGHT_MODULE_DIR;
if (!moduleDirectory) throw new Error("PLAYWRIGHT_MODULE_DIR must point to the temporary Playwright package installed by CI.");
const { chromium } = await import(pathToFileURL(join(moduleDirectory, "index.mjs")).href);
const baseUrl = process.env.QUANTAEDGE_ASSESSMENT_E2E_URL || "http://127.0.0.1:3100";
const artifactDirectory = process.env.QUANTAEDGE_ASSESSMENT_E2E_ARTIFACT_DIR || "artifacts/assessment-browser";
mkdirSync(artifactDirectory, { recursive: true });

const viewports = [
  { label: "desktop-1440", width: 1440, height: 1000 },
  { label: "laptop-1024", width: 1024, height: 900 },
  { label: "tablet-768", width: 768, height: 1024 },
  { label: "mobile-520", width: 520, height: 900 },
  { label: "mobile-390", width: 390, height: 844 },
  { label: "mobile-320", width: 320, height: 568 }
];
const courseId = 101;
const assessmentId = 501;
const attemptId = 8001;
const questionCount = 150;

function startWebServer() {
  const child = spawn("npm", ["run", "start", "--", "--hostname", "127.0.0.1", "--port", "3100"], {
    cwd: process.cwd(),
    stdio: "inherit",
    env: { ...process.env, NODE_ENV: "production", NEXT_TELEMETRY_DISABLED: "1", HOSTNAME: "127.0.0.1", PORT: "3100" },
    windowsHide: true
  });
  child.spawnError = null;
  child.on("error", error => { child.spawnError = error; });
  return child;
}
function stopWebServer(child) {
  if (!child || child.exitCode !== null) return;
  if (process.platform === "win32" && child.pid) {
    spawnSync("taskkill.exe", ["/PID", String(child.pid), "/T", "/F"], { stdio: "ignore", windowsHide: true });
  } else child.kill("SIGTERM");
}
async function waitForServer(child) {
  const startedAt = Date.now();
  console.log("[QA-STEP-START] Next.js assessment test server | " + baseUrl);
  for (let attempt = 0; attempt < 90; attempt += 1) {
    if (attempt === 0 || (attempt + 1) % 15 === 0) {
      console.log("[QA-PROGRESS] Next.js server readiness | attempt=" + (attempt + 1) + "/90 | elapsed=" + Math.round((Date.now() - startedAt) / 1000) + "s");
    }
    if (child.spawnError) throw new Error("Next.js server could not start: " + child.spawnError.message);
    if (child.exitCode !== null) throw new Error("Next.js server exited with code " + child.exitCode + ".");
    try {
      const response = await fetch(baseUrl + "/student/tests?courseId=" + courseId);
      if (response.ok) {
        console.log("[QA-STEP-END] Next.js server ready | HTTP " + response.status + " | elapsed=" + Math.round((Date.now() - startedAt) / 1000) + "s");
        return;
      }
    } catch {}
    await new Promise(resolve => setTimeout(resolve, 1000));
  }
  throw new Error("Next.js assessment test server did not become ready within 90 seconds.");
}
function responseJson(route, value, status = 200) {
  return route.fulfill({
    status,
    contentType: "application/json",
    headers: { "cache-control": "no-store" },
    body: JSON.stringify(value)
  });
}
function buildQuestions(savedAnswers, released) {
  return Array.from({ length: questionCount }, (_, index) => {
    const number = index + 1;
    const id = 10000 + number;
    const sectionCode = number <= 30 ? "LANGUAGE_QUALIFYING" : number <= 70 ? "GENERAL_STUDIES" : "COMPUTER_SCIENCE";
    const isDeletedQuestion = number === 31;
    const answer = isDeletedQuestion ? "" : savedAnswers.get(id) || "";
    const isNotAttempted = released && !isDeletedQuestion && answer === "E";
    const isCorrect = released && !isDeletedQuestion && answer === "A";
    const isIncorrect = released && !isDeletedQuestion && Boolean(answer) && answer !== "E" && !isCorrect;
    const isBlank = released && !isDeletedQuestion && !answer;
    return {
      attemptQuestionId: id, answerId: 20000 + number, question_type: "MCQ",
      prompt: "QA assessment question " + number + ": choose the option that matches this scenario.",
      options: [
        { key: "A", label: "Option A for question " + number },
        { key: "B", label: "Option B for question " + number },
        { key: "C", label: "Option C for question " + number },
        { key: "D", label: "Option D for question " + number },
        ...(!isDeletedQuestion ? [{ key: "E", label: "Not Attempted (E)", notAttempted: true }] : [])
      ],
      answer, answerStatus: isDeletedQuestion ? "DELETED" : released ? "GRADED" : "PENDING",
      maxMarks: 1, isDeletedQuestion,
      section_code: sectionCode,
      section_result_policy: sectionCode === "LANGUAGE_QUALIFYING" ? "QUALIFYING_ONLY" : "SCORED",
      topic: sectionCode, topic_tags: [sectionCode],
      isNotAttempted, isBlank,
      isCorrect: released ? (isCorrect ? true : isIncorrect ? false : null) : null,
      awardedMarks: released ? (isCorrect ? 1 : isNotAttempted ? 0 : isIncorrect || isBlank ? -0.333333333333 : 0) : null,
      penaltyMarks: released ? (isIncorrect || isBlank ? 0.333333333333 : 0) : null,
      correctAnswer: released && !isDeletedQuestion ? { kind: "OPTION", value: "A" } : null,
      explanation: released ? "QA explanation for question " + number + "." : undefined
    };
  });
}
function createFixture(failFirstSave = false, deadlineSeconds = 150 * 60, failAllSaves = false) {
  const state = {
    attempt: null, savedAnswers: new Map(), saveAttempts: new Map(), saveRequests: [],
    submissionCount: 0, startCount: 0, failFirstSave, failAllSaves, firstSaveFailureUsed: false,
    unhandledApi: [], apiRequests: [], lastSubmitPayload: null
  };
  const testCard = () => ({
    assessment_id: assessmentId, test_id: "BPSC-TRE-4-MOCK-01",
    title: "BPSC TRE-4.0 Mock Test 01",
    description: "Full-length 150-question BPSC TRE-4.0 mock assessment.",
    duration_minutes: 150, max_attempts: 1,
    attempts_used: state.attempt && state.attempt.status === "RELEASED" ? 1 : 0,
    question_count: questionCount, max_score: 120, assessment_type: "COMPETITIVE",
    scoring_policy_code: "BPSC_TRE_4_2026", is_generated: false,
    in_progress_attempt_id: state.attempt && state.attempt.status === "IN_PROGRESS" ? attemptId : null,
    latest_result_attempt_id: state.attempt && state.attempt.status === "RELEASED" ? attemptId : null
  });
  const buildAttempt = () => {
    const released = Boolean(state.attempt && state.attempt.status === "RELEASED");
    const submittedAt = released ? state.attempt.submitted_at : null;
    const questions = buildQuestions(state.savedAnswers, released);
    const summarizeSection = (sectionCode, sectionName, resultPolicy) => {
      const rows = questions.filter(question => question.section_code === sectionCode);
      const scoreableRows = rows.filter(question => !question.isDeletedQuestion);
      const correctCount = scoreableRows.filter(question => question.isCorrect === true).length;
      const incorrectCount = scoreableRows.filter(question => question.isCorrect === false).length;
      const blankCount = scoreableRows.filter(question => question.isBlank === true).length;
      const notAttemptedCount = scoreableRows.filter(question => question.isNotAttempted === true).length;
      const earnedMarks = correctCount;
      const penaltyMarks = (incorrectCount + blankCount) / 3;
      const decimal = value => Number(value.toFixed(12));
      return {
        section_code: sectionCode,
        section_name: sectionName,
        result_policy: resultPolicy,
        question_count: rows.length,
        correct_count: correctCount,
        incorrect_count: incorrectCount,
        unanswered_count: blankCount,
        blank_count: blankCount,
        not_attempted_count: notAttemptedCount,
        max_score: scoreableRows.length,
        earned_marks: decimal(earnedMarks),
        penalty_marks: decimal(penaltyMarks),
        net_score: decimal(earnedMarks - penaltyMarks)
      };
    };
    const language = summarizeSection("LANGUAGE_QUALIFYING", "Language", "QUALIFYING_ONLY");
    const generalStudies = summarizeSection("GENERAL_STUDIES", "General Studies", "SCORED");
    const computerScience = summarizeSection("COMPUTER_SCIENCE", "Computer Science", "SCORED");
    const meritScore = generalStudies.net_score + computerScience.net_score;
    const meritPenalty = generalStudies.penalty_marks + computerScience.penalty_marks;
    const decimal = value => Number(value.toFixed(12));
    return {
      attempt_id: attemptId, assessment_id: assessmentId, test_id: "BPSC-TRE-4-MOCK-01",
      course_id: courseId, attempt_number: 1, status: released ? "RELEASED" : "IN_PROGRESS",
      started_at: state.attempt.started_at,
      deadline_at: state.attempt.deadline_at,
      submitted_at: submittedAt, released_at: submittedAt,
      assessment_title: "BPSC TRE-4.0 Mock Test 01", subject_name: "BPSC TRE",
      questions,
      resultReleased: released,
      // The API's final_score and penalty_score represent merit-bearing sections only.
      // Language is reported separately and must never be folded into the 120-mark merit score.
      final_score: decimal(meritScore), auto_score: decimal(meritScore),
      penalty_score: decimal(meritPenalty), negative_marking_fraction: "0.333333333333",
      max_score: 119, scoring_policy_code: "BPSC_TRE_4_2026", scoring_policy_version: 1,
      merit_score: decimal(meritScore), merit_max_score: 119,
      language_qualifying_score: language.net_score, language_qualifying_max_score: 30,
      language_minimum_score: 9, language_minimum_percent: 30,
      language_qualifies: language.net_score >= 9,
      category_minimums: [
        { category_code: "GENERAL", label: "General / unreserved", minimum_percent: 40, minimum_marks: 48, denominator_marks: 120 },
        { category_code: "BC", label: "Backward Class", minimum_percent: 36.5, minimum_marks: 43.8, denominator_marks: 120 },
        { category_code: "EBC", label: "Extremely Backward Class", minimum_percent: 34, minimum_marks: 40.8, denominator_marks: 120 },
        { category_code: "SC_ST_WOMEN_DIVYANG", label: "SC / ST / Women / Divyang", minimum_percent: 32, minimum_marks: 38.4, denominator_marks: 120 }
      ],
      category_minimums_basis_note: "Reference thresholds only. Candidate category and domicile are not inferred.",
      result_policy_note: "Language is qualifying only; merit is based on General Studies and Computer Science.",
      section_results: [generalStudies, computerScience],
      qualifying_sections: [language]
    };
  };
  const resultHistory = () => {
    if (!state.attempt || state.attempt.status !== "RELEASED") return [];
    const scored = buildAttempt();
    return [{
      attempt_id: attemptId, assessment_id: assessmentId, test_id: "BPSC-TRE-4-MOCK-01",
      attempt_number: 1, status: "RELEASED", submitted_at: state.attempt.submitted_at,
      released_at: state.attempt.released_at, final_score: scored.final_score, max_score: scored.max_score,
      best_score: scored.final_score, attempt_count: 1,
      attempts: [{
        attempt_id: attemptId, attempt_number: 1, status: "RELEASED",
        submitted_at: state.attempt.submitted_at, released_at: state.attempt.released_at,
        final_score: scored.final_score, max_score: scored.max_score, scoring_policy_code: "BPSC_TRE_4_2026"
      }],
      assessment_title: "BPSC TRE-4.0 Mock Test 01", assessment_type: "COMPETITIVE",
      subject_name: "BPSC TRE", question_count: questionCount
    }];
  };

  async function install(page) {
    await page.route("**/api/v1/**", async route => {
      const request = route.request();
      const path = new URL(request.url()).pathname;
      const method = request.method().toUpperCase();
      state.apiRequests.push({ method, path });

      if (method === "GET" && path === "/api/v1/auth/me")
        return responseJson(route, { role: "STUDENT", workspace: "STUDENT", studentId: 77001, permissions: [] });
      if (method === "POST" && path === "/api/v1/auth/refresh")
        return responseJson(route, { refreshed: true });
      if (method === "GET" && path === "/api/v1/account/me/profile")
        return responseJson(route, { preferredLocale: "english" });
      if (method === "GET" && path === "/api/v1/students/me/profile")
        return responseJson(route, { display_name: "BPSC QA Candidate", learningLanguage: "en" });
      if (method === "GET" && path === "/api/v1/students/me/programs") {
        return responseJson(route, [{
          id: courseId, course_id: courseId, code: "BPSC_TRE_QA", course_key: "BPSC_TRE_QA",
          display_name: "BPSC TRE Computer Science Test Series",
          course_type_code: "ASSESSMENT", delivery_mode: "ASSESSMENT_ONLY",
          is_enrolled: true, enrolled: true, has_access: true, subjects: []
        }]);
      }
      if (method === "GET" && path === "/api/v1/institution/memberships/me") {
        return responseJson(route, { institutions: [], requiresInstitutionContext: false });
      }
      if (method === "GET" && path === "/api/v1/notifications") {
        return responseJson(route, { items: [], nextBeforeId: null });
      }
      if (method === "GET" && path.startsWith("/api/v1/institution/public/branding/")) {
        const code = path.split("/").pop();
        return responseJson(route, {
          institutionCode: code,
          displayName: "QuantaEdge",
          themeTokens: null,
          logoUrl: null,
          appIconUrl: null
        });
      }
      if (method === "GET" && path === "/api/v1/recommendations/next")
        return responseJson(route, { kind: "NONE" });
      if (method === "GET" && path === "/api/v1/learning/assessments")
        return responseJson(route, { items: [testCard()], total: 1 });
      if (method === "GET" && path === "/api/v1/learning/assessment-results") {
        const items = resultHistory();
        return responseJson(route, { items, total: items.length });
      }
      if (method === "GET" && path === "/api/v1/students/me/certificates/assessment-eligibility")
        return responseJson(route, { items: [] });
      if (method === "GET" && path === "/api/v1/learning/assessments/" + assessmentId + "/leaderboard") {
        return responseJson(route, {
          assessment_id: assessmentId, assessment_title: "BPSC TRE-4.0 Mock Test 01",
          max_score: 120, participant_count: 3,
          items: [
            { rank: 1, display_name: "Candidate One", student_name: "Candidate One", final_score: 96, score: 96, time_taken_seconds: 5100 },
            { rank: 2, display_name: "Candidate Two", student_name: "Candidate Two", final_score: 91, score: 91, time_taken_seconds: 5400 },
            { rank: 3, display_name: "QA Candidate", student_name: "QA Candidate", final_score: 82, score: 82, time_taken_seconds: 5700 }
          ],
          current_student: { rank: 3, display_name: "QA Candidate", student_name: "QA Candidate", final_score: 82, score: 82, time_taken_seconds: 5700 },
          ranking_criteria: ["MERIT_SCORE", "SUBMISSION_TIME"]
        });
      }
      if (method === "POST" && path === "/api/v1/learning/assessments/" + assessmentId + "/attempts") {
        if (state.attempt && state.attempt.status === "RELEASED")
          return responseJson(route, { message: "You have used all allowed attempts." }, 409);
        if (!state.attempt) {
          state.startCount += 1;
          state.attempt = {
            status: "IN_PROGRESS",
            started_at: new Date().toISOString(),
            deadline_at: new Date(Date.now() + deadlineSeconds * 1000).toISOString()
          };
        }
        return responseJson(route, buildAttempt(), 201);
      }
      const answerMatch = path.match(/^\/api\/v1\/learning\/assessment-attempts\/(\d+)\/answers$/);
      if (method === "PUT" && answerMatch && Number(answerMatch[1]) === attemptId) {
        const body = request.postDataJSON();
        const entries = Array.isArray(body && body.answers) ? body.answers : [];
        state.saveRequests.push(entries.map(item => ({ ...item })));
        if (entries.some(item => Number(item.attemptQuestionId) === 10031)) {
          return responseJson(route, { message: "Question 31 is deleted and read-only." }, 409);
        }
        for (const item of entries) {
          const questionId = Number(item.attemptQuestionId);
          state.saveAttempts.set(questionId, (state.saveAttempts.get(questionId) || 0) + 1);
        }
        const firstQuestionId = Number(entries[0] && entries[0].attemptQuestionId);
        if (firstQuestionId === 10001 && (state.failAllSaves || (state.failFirstSave && !state.firstSaveFailureUsed))) {
          state.firstSaveFailureUsed = true;
          return responseJson(route, { message: "Temporary QA network failure. Retry this save." }, 503);
        }
        for (const item of entries) {
          const questionId = Number(item.attemptQuestionId);
          if (questionId >= 10001 && questionId <= 10000 + questionCount)
            state.savedAnswers.set(questionId, String(item.answer == null ? "" : item.answer));
        }
        return responseJson(route, { saved: true, saved_count: entries.length, attempt_id: attemptId });
      }
      if (method === "POST" && path === "/api/v1/learning/assessment-attempts/" + attemptId + "/submit") {
        state.lastSubmitPayload = request.postDataJSON ? request.postDataJSON() : {};
        state.submissionCount += 1;
        state.attempt.status = "RELEASED";
        state.attempt.submitted_at = new Date().toISOString();
        state.attempt.released_at = state.attempt.submitted_at;
        return responseJson(route, buildAttempt());
      }
      if (method === "GET" && path === "/api/v1/learning/assessment-attempts/" + attemptId) {
        if (!state.attempt) return responseJson(route, { message: "Attempt not found." }, 404);
        return responseJson(route, buildAttempt());
      }
      if (method === "GET" && path === "/api/v1/learning/assessment-attempts/" + attemptId + "/incorrect-practice")
        return responseJson(route, { items: [] });

      state.unhandledApi.push({ method, path });
      console.error("[QA-UNHANDLED-API] " + method + " " + path);
      return responseJson(route, { message: "Unhandled isolated assessment API request: " + method + " " + path }, 501);
    });
  }
  return { state, install };
}
async function waitUntil(predicate, label, timeoutMs = 15000) {
  const started = Date.now();
  while (Date.now() - started < timeoutMs) {
    if (predicate()) return;
    await new Promise(resolve => setTimeout(resolve, 50));
  }
  throw new Error("Timed out waiting for " + label + ".");
}
async function assertNoHorizontalOverflow(page, label) {
  const data = await page.evaluate(() => ({
    viewportWidth: window.innerWidth,
    documentWidth: document.documentElement.scrollWidth,
    bodyWidth: document.body.scrollWidth,
    overflow: document.documentElement.scrollWidth > window.innerWidth + 1 ||
      document.body.scrollWidth > window.innerWidth + 1
  }));
  assert.equal(data.overflow, false, label + " has horizontal overflow: " + JSON.stringify(data));
}
async function clickResultActionAboveMobileNavigation(page, locator, label) {
  await locator.scrollIntoViewIfNeeded();
  const mobileNavigation = page.locator('nav.qe-student-mobile-nav[aria-label="Student navigation"]');
  if (await mobileNavigation.isVisible()) {
    const [actionBox, navigationBox] = await Promise.all([locator.boundingBox(), mobileNavigation.boundingBox()]);
    assert.ok(actionBox && navigationBox, label + " and student navigation must have measurable bounds.");
    assert.ok(actionBox.y + actionBox.height <= navigationBox.y + 1,
      label + " must remain fully visible above the fixed student navigation.");
  }
  await locator.click();
}
async function saveScreenshot(page, label) {
  await page.screenshot({ path: join(artifactDirectory, label + ".png"), fullPage: true, animations: "disabled" });
}
async function runStudentJourney(browser, viewport, options = {}) {
  const failFirstSave = Boolean(options.failFirstSave);
  const theme = options.theme || "light";
  const label = viewport.label + "-" + theme;
  const startedAt = Date.now();
  const fixture = createFixture(failFirstSave);
  const context = await browser.newContext({
    viewport: { width: viewport.width, height: viewport.height },
    deviceScaleFactor: 1,
    isMobile: viewport.width <= 520,
    hasTouch: viewport.width <= 520,
    colorScheme: theme,
    reducedMotion: "reduce"
  });
  // The real student proxy requires a workspace-scoped session cookie before
  // the mocked /auth/me response can be reached. Keep the fixture isolated
  // from production credentials while exercising the same route boundary.
  await context.addCookies([{ name: "QE_STUDENT_SESSION", value: "qa-student-session", url: baseUrl }]);
  await context.addInitScript(values => {
    localStorage.setItem("qe-locale", values.locale);
    localStorage.setItem("qe-learning-language", values.learningLanguage);
    localStorage.setItem("qe.appearance-mode.v1", values.appearance);
  }, { locale: "english", learningLanguage: "en", appearance: theme });
  const page = await context.newPage();
  const pageErrors = [];
  page.on("pageerror", error => { pageErrors.push(error.stack || error.message); console.error("[QA-PAGE-ERROR] " + label + " | " + (error.stack || error.message)); });
  page.on("console", message => { if (message.type() === "error") console.error("[QA-BROWSER-CONSOLE] " + label + " | " + message.text()); });
  await fixture.install(page);

  try {
    console.log("[QA-CASE-START] BPSC-UI-01 | full student exam journey | viewport=" + label);
    await page.goto(baseUrl + "/student/tests?courseId=" + courseId, { waitUntil: "domcontentloaded" });
    await page.getByRole("heading", { name: "Tests available to you" }).waitFor({ state: "visible", timeout: 30000 });
    await page.getByRole("article").filter({ hasText: "BPSC TRE-4.0 Mock Test 01" }).waitFor({ state: "visible" });
    await assertNoHorizontalOverflow(page, label + " catalogue");
    await saveScreenshot(page, label + "-catalogue");

    // Leaderboard is a released-only read journey and must not create an attempt.
    await page.getByRole("button", { name: /Top 20 Leaderboard/i }).click();
    const leaderboard = page.getByRole("dialog", { name: /BPSC TRE-4.0 Mock Test 01/i });
    await leaderboard.waitFor({ state: "visible" });
    await leaderboard.getByText("Candidate One").waitFor({ state: "visible" });
    assert.equal(fixture.state.startCount, 0, "Opening leaderboard must not create an attempt.");
    await leaderboard.getByRole("button", { name: /Close leaderboard/i }).first().click();

    // Pre-start instructions are visible before the user confirms and the timer starts.
    await page.getByRole("button", { name: "Start test", exact: true }).click();
    const instructions = page.getByRole("dialog", { name: "Before you begin" });
    await instructions.waitFor({ state: "visible" });
    await instructions.getByText(/150 questions in 150 minutes/i).waitFor({ state: "visible" });
    await instructions.getByText(/E \(Not Attempted\)/i).waitFor({ state: "visible" });
    assert.equal(fixture.state.startCount, 0, "Attempt must not start before explicit confirmation.");
    await instructions.getByRole("button", { name: "Start test", exact: true }).click();
    await page.getByText(/Question 1 of 150/i).waitFor({ state: "visible" });
    assert.equal(fixture.state.startCount, 1, "Explicit confirmation must create exactly one attempt.");
    await assertNoHorizontalOverflow(page, label + " active attempt");
    await saveScreenshot(page, label + "-attempt-q1");

    // The first save fails once. The selected answer stays on screen; changing it
    // triggers a retry, and the final E selection is confirmed in the server fixture.
    await page.locator('input[type="radio"][value="E"]').check();
    if (failFirstSave) {
      await waitUntil(() => fixture.state.firstSaveFailureUsed, "first simulated answer-save failure");
      await page.getByRole("alert").filter({ hasText: /Temporary QA network failure/i }).waitFor({ state: "visible" });
      assert.equal(fixture.state.savedAnswers.has(10001), false, "A failed write must not be reported as persisted.");
      await page.locator('input[type="radio"][value="A"]').check();
      await waitUntil(() => fixture.state.savedAnswers.get(10001) === "A", "answer-save retry");
      await page.locator('input[type="radio"][value="E"]').check();
    }
    await waitUntil(() => fixture.state.savedAnswers.get(10001) === "E", "E answer persistence");

    await page.getByRole("button", { name: /Next question/i }).click();
    await page.getByText(/Question 2 of 150/i).waitFor({ state: "visible" });
    await page.locator('input[type="radio"][value="A"]').check();
    await waitUntil(() => fixture.state.savedAnswers.get(10002) === "A", "correct answer persistence");

    // Keep question 3 genuinely empty and question 4 incorrectly answered.
    await page.getByRole("button", { name: /Next question/i }).click();
    await page.getByText(/Question 3 of 150/i).waitFor({ state: "visible" });
    assert.equal(fixture.state.savedAnswers.has(10003), false, "Empty response must remain distinct from E.");
    await page.getByRole("button", { name: /Next question/i }).click();
    await page.getByText(/Question 4 of 150/i).waitFor({ state: "visible" });
    await page.locator('input[type="radio"][value="B"]').check();
    await waitUntil(() => fixture.state.savedAnswers.get(10004) === "B", "incorrect answer persistence");

    // A deleted source item stays visible with all original options, but no option can be changed.
    const deletedJump = page.locator('button[aria-label^="Question 31"]');
    if (!(await deletedJump.isVisible())) {
      const toggle = page.getByRole("button", { name: "Jump to question", exact: true });
      await toggle.click();
    }
    await deletedJump.waitFor({ state: "visible" });
    await deletedJump.click();
    await page.getByText(/Question 31 of 150/i).waitFor({ state: "visible" });
    await page.getByRole("status", { name: /Deleted question, read only/i }).waitFor({ state: "visible" });
    await page.getByText(/deleted in the adopted final answer key/i).waitFor({ state: "visible" });
    const deletedOptions = page.locator('input[name="question-10031"]');
    assert.equal(await deletedOptions.count(), 4, "The deleted question's original source options must remain visible.");
    assert.equal(await page.locator('input[name="question-10031"][value="E"]').count(), 0,
      "Do not append the BPSC runtime-only E option to a deleted source item.");
    for (let optionIndex = 0; optionIndex < await deletedOptions.count(); optionIndex += 1) {
      assert.equal(await deletedOptions.nth(optionIndex).isDisabled(), true,
        "Deleted question options must be read-only at every viewport.");
    }
    assert.equal(fixture.state.savedAnswers.has(10031), false, "No answer may be persisted for a deleted question.");
    assert.equal(fixture.state.saveRequests.flat().some(item => Number(item.attemptQuestionId) === 10031), false,
      "The client must not send a deleted question in an answer-save request.");
    await page.getByRole("button", { name: /Next question/i }).click();
    await page.getByText(/Question 32 of 150/i).waitFor({ state: "visible" });

    // Exit through the learner's own back action and resume the exact same attempt.
    await page.getByRole("button", { name: /Tests & Results/i }).click();
    await page.getByRole("button", { name: "Resume test", exact: true }).waitFor({ state: "visible" });
    await page.getByRole("button", { name: "Resume test", exact: true }).click();
    await page.getByText(/Question 1 of 150/i).waitFor({ state: "visible" });
    assert.equal(fixture.state.startCount, 1, "Resume must not create a second attempt.");
    assert.equal(fixture.state.savedAnswers.get(10001), "E");
    assert.equal(fixture.state.savedAnswers.get(10002), "A");
    assert.equal(fixture.state.savedAnswers.get(10004), "B");

    // A 150-question navigator remains available but collapses on narrow touch screens.
    if (viewport.width <= 820) {
      const toggle = page.getByRole("button", { name: "Jump to question", exact: true });
      await toggle.waitFor({ state: "visible" });
      await page.getByRole("button", { name: "Question 150", exact: true }).waitFor({ state: "hidden" });
      await toggle.click();
      await page.getByRole("button", { name: "Question 150", exact: true }).waitFor({ state: "visible" });
      await page.getByRole("button", { name: "Question 150", exact: true }).click();
    } else {
      await page.getByRole("button", { name: "Question 150", exact: true }).click();
    }
    await page.getByText(/Question 150 of 150/i).waitFor({ state: "visible" });
    await assertNoHorizontalOverflow(page, label + " question 150");
    await saveScreenshot(page, label + "-attempt-q150");

    await page.getByRole("button", { name: /Review.*submit/i }).click();
    await page.getByText(/Submit this test/i).waitFor({ state: "visible" });
    await page.getByRole("button", { name: "Submit test", exact: true }).click();
    await page.getByText(/Merit score/i).first().waitFor({ state: "visible", timeout: 20000 });
    assert.equal(fixture.state.submissionCount, 1, "A user submission must be recorded once.");
    assert.equal(fixture.state.savedAnswers.get(10001), "E");
    assert.equal(fixture.state.savedAnswers.get(10002), "A");
    assert.equal(fixture.state.savedAnswers.get(10004), "B");
    assert.equal(fixture.state.savedAnswers.has(10003), false);
    assert.equal(fixture.state.unhandledApi.length, 0,
      "Every browser API call needs an explicit fixture: " + JSON.stringify(fixture.state.unhandledApi));
    await page.getByText(/Qualifying language section/i).waitFor({ state: "visible" });
    const meritScoreText = (await page.locator('[class*="resultScorePrimary"] strong').innerText())
      .split(" ").join("").split(String.fromCharCode(10)).join("").split(String.fromCharCode(9)).join("");
    assert.equal(meritScoreText, "-39.666666666667/119",
      "The 119-mark merit score must exclude both the qualifying language section and deleted question 31.");
    await page.getByText("-8.33 / 30", { exact: true }).waitFor({ state: "visible" });
    const meritPenaltyText = await page.getByText(/Total merit-section negative marking/i).innerText();
    assert.ok(meritPenaltyText.includes("39.666666666667"),
      "Merit penalty must include the 119 remaining scored blanks, not qualifying-section or deleted-question penalties.");
    await page.getByText("1 incorrect · 27 blank · 1 E selected", { exact: true }).waitFor({ state: "visible" });
    await assertNoHorizontalOverflow(page, label + " released result");
    await saveScreenshot(page, label + "-released-result-q150");

    // Reopen the released result from history and check that the three outcomes are
    // distinguishable in customer-facing review, not merely in a source-code assertion.
    await clickResultActionAboveMobileNavigation(page, page.getByRole("button", { name: /Back to results/i }), label + " Back to results");
    await page.getByRole("button", { name: /Open latest attempt/i }).waitFor({ state: "visible", timeout: 20000 });
    await page.getByRole("button", { name: /Open latest attempt/i }).click();
    await page.getByText(/E selected.*zero marks.*no penalty/i).waitFor({ state: "visible" });
    await page.getByRole("button", { name: /Next/i }).last().click();
    await page.getByText(/Correct/i).first().waitFor({ state: "visible" });
    await page.getByRole("button", { name: /Next/i }).last().click();
    await page.getByText(/Not answered/i).first().waitFor({ state: "visible" });
    await page.getByRole("button", { name: /Next/i }).last().click();
    await page.getByText(/Incorrect/i).first().waitFor({ state: "visible" });
    await saveScreenshot(page, label + "-review-q4");

    await clickResultActionAboveMobileNavigation(page, page.getByRole("button", { name: /Back to results/i }), label + " Back to results");
    await page.getByRole("button", { name: /Available tests/i }).click();
    const exhaustedCard = page.getByRole("article").filter({ hasText: "BPSC TRE-4.0 Mock Test 01" });
    const exhaustedAction = exhaustedCard.getByRole("button", { name: /attempts used/i });
    await exhaustedAction.waitFor({ state: "visible", timeout: 20000 });
    assert.equal(await exhaustedAction.isDisabled(), true,
      "The catalogue must prevent a learner from starting a new attempt after the configured limit.");
    assert.equal(fixture.state.startCount, 1, "The exhausted attempt must not be recreated.");
    await page.getByRole("button", { name: /My results/i }).click();
    await page.getByRole("button", { name: /^Leaderboard$/i }).waitFor({ state: "visible", timeout: 20000 });
    assert.equal(fixture.state.startCount, 1);
    assert.equal(fixture.state.submissionCount, 1);
    assert.equal(pageErrors.length, 0, "Browser runtime errors: " + pageErrors.join(" | "));

    const result = {
      caseId: "BPSC-UI-01", viewport: label, status: "PASS",
      elapsedMs: Date.now() - startedAt, width: viewport.width, height: viewport.height,
      failFirstSave, startCount: fixture.state.startCount, submissionCount: fixture.state.submissionCount,
      saveRequests: fixture.state.saveRequests.length, savedResponseCount: fixture.state.savedAnswers.size,
      apiRequestCount: fixture.state.apiRequests.length
    };
    console.log("[QA-CASE-PASS] BPSC-UI-01 | " + label + " | " + result.elapsedMs + "ms | " + result.apiRequestCount + " API calls | screenshots retained");
    return result;
  } catch (error) {
    await page.screenshot({ path: join(artifactDirectory, label + "-failure.png"), fullPage: true }).catch(() => {});
    console.error("[QA-CASE-FAIL] BPSC-UI-01 | " + label + " | " + (error instanceof Error ? error.stack : String(error)));
    throw error;
  } finally {
    await context.close();
  }
}


async function runAutomaticExpiryJourney(browser, failAllSaves = false) {
  const label = failAllSaves ? "mobile-390-auto-submit-persistent-save-failure" : "mobile-390-auto-submit-expiry";
  const startedAt = Date.now();
  // Exercise both recovery and the hard-deadline fallback when persistence remains unavailable.
  const fixture = createFixture(true, 10, failAllSaves);
  const context = await browser.newContext({
    viewport: { width: 390, height: 844 },
    deviceScaleFactor: 1,
    isMobile: true,
    hasTouch: true,
    colorScheme: "light",
    reducedMotion: "reduce"
  });
  // Match the same student-scoped route boundary used by the other viewport
  // journeys; this separate deadline scenario must not start unauthenticated.
  await context.addCookies([{ name: "QE_STUDENT_SESSION", value: "qa-student-session", url: baseUrl }]);
  await context.addInitScript(() => {
    localStorage.setItem("qe-locale", "english");
    localStorage.setItem("qe-learning-language", "en");
    localStorage.setItem("qe.appearance-mode.v1", "light");
  });
  const page = await context.newPage();
  const pageErrors = [];
  page.on("pageerror", error => pageErrors.push(error.message));
  await fixture.install(page);
  try {
    console.log("[QA-CASE-START] BPSC-UI-02 | deadline auto-submit with failed pending autosave | viewport=" + label);
    await page.goto(baseUrl + "/student/tests?courseId=" + courseId, { waitUntil: "domcontentloaded" });
    await page.getByRole("heading", { name: "Tests available to you" }).waitFor({ state: "visible", timeout: 30000 });
    await page.getByRole("button", { name: "Start test", exact: true }).click();
    await page.getByRole("dialog", { name: "Before you begin" }).getByRole("button", { name: "Start test", exact: true }).click();
    await page.getByText(/Question 1 of 150/i).waitFor({ state: "visible" });
    await page.locator('input[type="radio"][value="A"]').check();

    await waitUntil(() => fixture.state.firstSaveFailureUsed, "first failed autosave before deadline");
    assert.equal(fixture.state.savedAnswers.has(10001), false,
      "The failing autosave must not be treated as a persisted answer.");
    await waitUntil(() => fixture.state.submissionCount === 1, "automatic server-deadline submission", 25000);
    await page.getByText(/Merit score/i).first().waitFor({ state: "visible", timeout: 20000 });

    if (failAllSaves) {
      assert.equal(fixture.state.savedAnswers.has(10001), false,
        "A response that never received a successful save must not appear in the persisted result.");
      await page.getByText(/latest answers could not be saved and are not included in this result/i).waitFor({ state: "visible" });
    } else {
      assert.equal(fixture.state.savedAnswers.get(10001), "A",
        "The pending response must be flushed successfully before the timer-driven submit.");
    }
    assert.equal(fixture.state.submissionCount, 1, "Timer expiry must submit the attempt exactly once.");
    const saveIndex = fixture.state.apiRequests.findIndex(item => item.method === "PUT" &&
      item.path === "/api/v1/learning/assessment-attempts/" + attemptId + "/answers");
    const submitIndex = fixture.state.apiRequests.findIndex(item => item.method === "POST" &&
      item.path === "/api/v1/learning/assessment-attempts/" + attemptId + "/submit");
    assert.ok(saveIndex >= 0 && submitIndex > saveIndex,
      "Pending answers must be retried before the automatic submission request.");
    assert.equal(fixture.state.unhandledApi.length, 0);
    assert.equal(pageErrors.length, 0, "Browser runtime errors: " + pageErrors.join(" | "));
    await assertNoHorizontalOverflow(page, label);
    await saveScreenshot(page, label + "-result");

    const result = {
      caseId: "BPSC-UI-02",
      viewport: label,
      status: "PASS",
      elapsedMs: Date.now() - startedAt,
      firstSaveFailed: fixture.state.firstSaveFailureUsed,
      successfulAnswer: fixture.state.savedAnswers.get(10001),
      submissionCount: fixture.state.submissionCount,
      apiRequestCount: fixture.state.apiRequests.length
    };
    console.log("[QA-CASE-PASS] " + (failAllSaves ? "BPSC-UI-03" : "BPSC-UI-02") + " | " + label + " | " + result.elapsedMs + "ms | " + (failAllSaves ? "deadline finalization disclosed unsaved response" : "auto-submit retried the failed answer save"));
    return result;
  } catch (error) {
    await page.screenshot({ path: join(artifactDirectory, label + "-failure.png"), fullPage: true }).catch(() => {});
    console.error("[QA-CASE-FAIL] BPSC-UI-02 | " + label + " | " + (error instanceof Error ? error.stack : String(error)));
    throw error;
  } finally {
    await context.close();
  }
}

const server = startWebServer();
let browser;
const results = [];
const failures = [];
try {
  await waitForServer(server);
  browser = await chromium.launch({ headless: true });
  for (const viewport of viewports) {
    try {
      results.push(await runStudentJourney(browser, viewport, {
        failFirstSave: viewport.width === 1440,
        theme: "light"
      }));
    } catch (error) {
      failures.push({ viewport: viewport.label, error: error instanceof Error ? error.message : String(error) });
    }
  }
  try {
    results.push(await runStudentJourney(browser, { label: "mobile-390-dark", width: 390, height: 844 }, {
      failFirstSave: false, theme: "dark"
    }));
  } catch (error) {
    failures.push({ viewport: "mobile-390-dark", error: error instanceof Error ? error.message : String(error) });
  }
  try {
    results.push(await runAutomaticExpiryJourney(browser));
    results.push(await runAutomaticExpiryJourney(browser, true));
  } catch (error) {
    failures.push({ viewport: "mobile-390-auto-submit-expiry", error: error instanceof Error ? error.message : String(error) });
  }
} finally {
  if (browser) await browser.close();
  stopWebServer(server);
}

const summary = {
  suite: "QuantaEdge student assessment browser acceptance",
  createdAt: new Date().toISOString(),
  baseUrl,
  testedViewports: results.length + failures.length,
  passed: results.length,
  failed: failures.length,
  results,
  failures
};
writeFileSync(join(artifactDirectory, "summary.json"), JSON.stringify(summary, null, 2) + "\n");
writeFileSync(join(artifactDirectory, "summary.txt"), [
  summary.suite, "Base URL: " + baseUrl,
  "Viewports: " + summary.testedViewports,
  "Passed: " + summary.passed, "Failed: " + summary.failed,
  ...results.map(item => "PASS " + item.viewport + " " + item.elapsedMs + "ms"),
  ...failures.map(item => "FAIL " + item.viewport + ": " + item.error)
].join("\n") + "\n");

if (failures.length) throw new Error(failures.length + " assessment browser acceptance viewport(s) failed. See " + join(artifactDirectory, "summary.json") + ".");
console.log("[QA-SUITE-PASS] QuantaEdge student assessment browser acceptance | " + results.length + "/" + results.length + " viewports.");
