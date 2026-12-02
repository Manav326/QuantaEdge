import assert from "node:assert/strict";
import { mkdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { pathToFileURL } from "node:url";
import { spawn, spawnSync } from "node:child_process";

const moduleDirectory = process.env.PLAYWRIGHT_MODULE_DIR;
if (!moduleDirectory) throw new Error("PLAYWRIGHT_MODULE_DIR must point to the temporary Playwright package.");
const { chromium } = await import(pathToFileURL(join(moduleDirectory, "index.mjs")).href);
const baseUrl = process.env.QUANTAEDGE_ASSESSMENT_ADMIN_E2E_URL || "http://127.0.0.1:3101";
const artifactDirectory = process.env.QUANTAEDGE_ASSESSMENT_ADMIN_ARTIFACT_DIR || "artifacts/assessment-admin-browser";
mkdirSync(artifactDirectory, { recursive: true });

const courseId = 9101;
const viewports = [
  { label: "desktop-1440", width: 1440, height: 1000 },
  { label: "tablet-768", width: 768, height: 1024 },
  { label: "mobile-390", width: 390, height: 844 },
  { label: "mobile-320", width: 320, height: 568 }
];

function startServer() {
  const child = spawn("npm", ["run", "dev", "--", "--hostname", "127.0.0.1", "--port", "3101"], {
    cwd: process.cwd(),
    stdio: "inherit",
    env: { ...process.env, NODE_ENV: "development", NEXT_TELEMETRY_DISABLED: "1", HOSTNAME: "127.0.0.1", PORT: "3101" },
    windowsHide: true
  });
  child.spawnError = null;
  child.on("error", error => { child.spawnError = error; });
  return child;
}
function stopServer(child) {
  if (!child || child.exitCode !== null) return;
  if (process.platform === "win32" && child.pid) {
    spawnSync("taskkill.exe", ["/PID", String(child.pid), "/T", "/F"], { stdio: "ignore", windowsHide: true });
  } else child.kill("SIGTERM");
}
async function waitForServer(child) {
  const startedAt = Date.now();
  console.log("[QA-STEP-START] Admin assessment test server | " + baseUrl);
  for (let attempt = 0; attempt < 90; attempt += 1) {
    if (child.spawnError) throw new Error("Admin Next.js server could not start: " + child.spawnError.message);
    if (child.exitCode !== null) throw new Error("Admin Next.js server exited with code " + child.exitCode + ".");
    try {
      const response = await fetch(baseUrl + "/content/assessment-course");
      if (response.ok) {
        console.log("[QA-STEP-END] Admin server ready | HTTP " + response.status + " | " + Math.round((Date.now() - startedAt) / 1000) + "s");
        return;
      }
    } catch {}
    await new Promise(resolve => setTimeout(resolve, 1000));
  }
  throw new Error("Admin assessment test server did not become ready within 90 seconds.");
}
function json(route, payload, status = 200) {
  return route.fulfill({
    status, contentType: "application/json", headers: { "cache-control": "no-store" },
    body: JSON.stringify(payload)
  });
}
function createFixture() {
  const state = {
    apiRequests: [],
    unhandledApi: [],
    courseCreateCount: 0,
    validateCount: 0,
    importCount: 0,
    publishCount: 0,
    validatedPackages: [],
    importedPackages: [],
    course: null
  };
  async function install(page) {
    await page.route("**/api/v1/**", async route => {
      const request = route.request();
      const path = new URL(request.url()).pathname;
      const method = request.method().toUpperCase();
      state.apiRequests.push({ method, path });

      if (method === "GET" && path === "/api/v1/auth/me") {
        return json(route, {
          authenticated: true,
          staffId: 99001,
          userId: 99001,
          role: "CONTENT_MANAGER",
          displayName: "Assessment QA Editor",
          workspace: "EDUCATION_ADMIN",
          permissions: ["CONTENT_VIEW", "CONTENT_CREATE", "CONTENT_EDIT"]
        });
      }
      if (method === "POST" && path === "/api/v1/auth/refresh") return json(route, { refreshed: true });
      if (method === "GET" && path === "/api/v1/admin/content/institution-context") {
        return json(route, {
          institution_id: 2,
          tenant_code: "QUANTA-EDGE",
          display_name: "QuantaEdge",
          is_default: true
        });
      }
      if (method === "GET" && path === "/api/v1/institution/public/branding/QUANTA-EDGE") {
        return json(route, {
          institutionCode: "QUANTA-EDGE",
          displayName: "QuantaEdge",
          tagline: "Smarter Decisions. Greater Growth.",
          logoUrl: null,
          appIconUrl: null,
          brandingVersion: 1,
          themeTokens: {}
        });
      }
      if (method === "GET" && path === "/api/v1/admin/notifications/inbox") {
        return json(route, { items: [], nextBeforeId: null });
      }
      if (method === "POST" && path === "/api/v1/admin/content/courses") {
        const body = request.postDataJSON();
        state.courseCreateCount += 1;
        state.course = { courseId, publicId: "BPSCQA01", displayName: body.displayName, releaseStatus: "DRAFT" };
        return json(route, state.course, 201);
      }
      if (method === "POST" && path === "/api/v1/admin/assessments/validate-package") {
        const body = request.postDataJSON();
        state.validateCount += 1;
        state.validatedPackages.push(body);
        const pkg = body.package || {};
        return json(route, {
          valid: true,
          issues: [],
          questionCount: Array.isArray(pkg.questions) ? pkg.questions.length : 0,
          sectionCount: Array.isArray(pkg.sections) ? pkg.sections.length : 0,
          title: pkg.title,
          assessmentType: pkg.assessment_type,
          durationMinutes: pkg.configuration && pkg.configuration.duration_minutes,
          maxAttempts: pkg.configuration && pkg.configuration.max_attempts,
          willCreateAs: "DRAFT",
          publishesAutomatically: false
        });
      }
      if (method === "POST" && path === "/api/v1/admin/assessments/import-package") {
        const body = request.postDataJSON();
        state.importCount += 1;
        state.importedPackages.push(body);
        return json(route, {
          imported: true,
          idempotent: false,
          packId: 7102,
          assessmentId: 7101,
          questionCount: Array.isArray(body.package && body.package.questions) ? body.package.questions.length : 0,
          message: "Imported as DRAFT. Subject-expert review and institutional publication gates remain required."
        }, 201);
      }
      if (method === "POST" && /\/publish(?:\/|$)/.test(path)) {
        state.publishCount += 1;
        return json(route, { message: "Publishing is forbidden in this test fixture." }, 403);
      }

      state.unhandledApi.push({ method, path });
      console.error("[QA-UNHANDLED-ADMIN-API] " + method + " " + path);
      return json(route, { message: "Unhandled Admin acceptance API call: " + method + " " + path }, 501);
    });
  }
  return { state, install };
}
async function noHorizontalOverflow(page, label) {
  const value = await page.evaluate(() => ({
    viewport: window.innerWidth,
    document: document.documentElement.scrollWidth,
    body: document.body.scrollWidth,
    overflow: document.documentElement.scrollWidth > window.innerWidth + 1 ||
      document.body.scrollWidth > window.innerWidth + 1
  }));
  assert.equal(value.overflow, false, label + " has horizontal overflow: " + JSON.stringify(value));
}
async function screenshot(page, label) {
  await page.screenshot({ path: join(artifactDirectory, label + ".png"), fullPage: true, animations: "disabled" });
}
async function waitUntil(predicate, label, timeoutMs = 15000) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    if (predicate()) return;
    await new Promise(resolve => setTimeout(resolve, 50));
  }
  throw new Error("Timed out waiting for " + label + ".");
}
async function runAdminJourney(browser, viewport) {
  const label = viewport.label;
  const start = Date.now();
  const fixture = createFixture();
  const context = await browser.newContext({
    viewport: { width: viewport.width, height: viewport.height },
    deviceScaleFactor: 1,
    isMobile: viewport.width <= 520,
    hasTouch: viewport.width <= 520,
    reducedMotion: "reduce"
  });
  // The Admin proxy gates protected routes on the staff session cookie;
  // the mocked /auth/me endpoint supplies the isolated QA identity.
  await context.addCookies([{ name: "QE_STAFF_SESSION", value: "qa-staff-session", url: baseUrl }]);
  const page = await context.newPage();
  const errors = [];
  page.on("pageerror", error => errors.push(error.message));
  await fixture.install(page);
  try {
    console.log("[QA-CASE-START] BPSC-ADMIN-01 | course create → profile → validate → draft import | viewport=" + label);
    await page.goto(baseUrl + "/content/assessment-course", { waitUntil: "domcontentloaded" });
    await page.getByRole("heading", { name: "Assessment course importer" }).waitFor({ state: "visible", timeout: 30000 });
    await noHorizontalOverflow(page, label + " initial course form");
    await screenshot(page, label + "-course-form");

    await page.locator("#assessment-course-name").fill("BPSC TRE Computer Science QA Test Series");
    await page.locator("#assessment-course-version").fill("BPSC-TRE-QA-1");
    await page.getByRole("button", { name: "Create draft course", exact: true }).click();
    await page.getByText("Draft course created.", { exact: false }).waitFor({ state: "visible" });
    assert.equal(fixture.state.courseCreateCount, 1);
    assert.equal(fixture.state.course.releaseStatus, "DRAFT");
    await page.getByText("BPSCQA01", { exact: true }).waitFor({ state: "visible" });

    await page.getByRole("button", { name: "Load example", exact: true }).click();
    await page.getByRole("heading", { name: /EXAMPLE-ONLY-assessment-package\.json/ }).waitFor({ state: "visible" });
    await page.locator("#package-id-0").fill("bpsc-tre4-qa-mock-01");
    await page.locator("#package-version-0").fill("1.0.0");
    await page.locator("#package-title-0").fill("BPSC TRE-4.0 QA Mock 01");
    await page.locator("#package-type-0").selectOption("MOCK_EXAM");
    await page.locator("#issuer-0").fill("BPSC");
    await page.locator("#exam-name-0").fill("TRE Computer Science");
    await page.locator("#cycle-0").fill("TRE-4 QA fixture");
    await page.locator("#source-url-0").fill("https://example.test/bpsc-tre4-qa-fixture.pdf");
    await page.locator("#rights-0").selectOption("CLEARED_FOR_INTERNAL_USE");
    await page.getByRole("button", { name: "Edit sections and question content", exact: true }).click();
    await page.getByText("Question 1", { exact: true }).waitFor({ state: "visible" });
    // Simulate a pre-existing malformed package: two options and a two-mark question.
    await page.locator("#q-marks-0-0").fill("2");
    await page.getByRole("button", { name: "Add option (up to 5)", exact: true }).click();
    await page.getByRole("button", { name: "Add option (up to 5)", exact: true }).click();
    await page.locator("#scoring-profile-0").selectOption("BPSC_TRE_4_2026");

    // The profile normalizes existing questions and locks all notification-mandated fields.
    for (const [id, value] of [
      ["duration-0", "150"],
      ["marks-0", "1"],
      ["negative-0", "0.33"],
      ["unanswered-0", "0"],
      ["q-marks-0-0", "1"]
    ]) {
      const field = page.locator("#" + id);
      await field.waitFor({ state: "visible" });
      assert.equal(await field.inputValue(), value, id + " must take the mandated BPSC setting.");
      assert.equal(await field.isDisabled(), true, id + " must be locked for the BPSC policy.");
    }
    const optionRows = page.locator('[class*="optionEditorRow"]');
    assert.equal(await optionRows.count(), 4, "The BPSC source paper must contain exactly options A-D.");
    assert.equal(await page.getByRole("button", { name: "Add option (up to 5)", exact: true }).isDisabled(), true);
    assert.equal(await page.getByRole("button", { name: "Remove", exact: true }).first().isDisabled(), true);
    await noHorizontalOverflow(page, label + " editable package");
    await screenshot(page, label + "-package-editor");

    if (viewport.width <= 640) {
      const optionRows = page.locator('[class*="optionEditorRow"]');
      await optionRows.first().waitFor({ state: "visible" });
      const columns = await optionRows.first().evaluate(element => getComputedStyle(element).gridTemplateColumns);
      assert.ok(columns.trim().split(/\s+/).length <= 3,
        "The phone option editor must use at most three grid tracks, got: " + columns);
    }

    await page.getByRole("button", { name: "Validate all packages", exact: true }).click();
    await page.getByText("Validation passed", { exact: true }).waitFor({ state: "visible" });
    await waitUntil(() => fixture.state.validateCount === 1, "one server-side package validation");
    const validated = fixture.state.validatedPackages[0].package;
    assert.equal(validated.configuration.scoring_policy_code, "BPSC_TRE_4_2026");
    assert.equal(Number(validated.configuration.duration_minutes), 150);
    assert.equal(Number(validated.configuration.marks_per_question), 1);
    assert.equal(Number(validated.configuration.negative_marking_fraction), 0.33);
    assert.equal(Number(validated.configuration.unanswered_mark), 0);
    assert.equal(validated.questions[0].marks, 1);
    assert.deepEqual(validated.questions[0].options.map(option => option.key), ["A", "B", "C", "D"]);
    assert.equal(validated.editorial.status, "DRAFT");
    assert.equal(validated.editorial.student_delivery_allowed, false);
    assert.equal(fixture.state.importCount, 0, "Validation must not import or publish any assessment.");
    await screenshot(page, label + "-validated-draft");

    await page.getByRole("button", { name: "Import all as drafts", exact: true }).click();
    await page.getByText("Imported as draft", { exact: true }).waitFor({ state: "visible" });
    await page.getByText("Imported or verified all 1 package(s)", { exact: false }).waitFor({ state: "visible" });
    assert.equal(fixture.state.importCount, 1);
    assert.equal(fixture.state.importedPackages.length, 1);
    assert.equal(fixture.state.importedPackages[0].courseId, courseId);
    assert.equal(fixture.state.importedPackages[0].package.editorial.status, "DRAFT");
    assert.equal(fixture.state.importedPackages[0].package.editorial.student_delivery_allowed, false);
    assert.equal(fixture.state.publishCount, 0, "Admin import must never publish an exam.");
    assert.equal(fixture.state.unhandledApi.length, 0,
      "Every Admin API call must have a fixture: " + JSON.stringify(fixture.state.unhandledApi));
    assert.equal(errors.length, 0, "Browser runtime errors: " + errors.join(" | "));
    await noHorizontalOverflow(page, label + " imported draft");
    await screenshot(page, label + "-imported-draft");

    const result = {
      caseId: "BPSC-ADMIN-01",
      viewport: label,
      width: viewport.width,
      height: viewport.height,
      status: "PASS",
      elapsedMs: Date.now() - start,
      courseCreateCount: fixture.state.courseCreateCount,
      validateCount: fixture.state.validateCount,
      importCount: fixture.state.importCount,
      publishCount: fixture.state.publishCount,
      apiRequestCount: fixture.state.apiRequests.length
    };
    console.log("[QA-CASE-PASS] BPSC-ADMIN-01 | " + label + " | " + result.elapsedMs + "ms | " + result.apiRequestCount + " API calls");
    return result;
  } catch (error) {
    await page.screenshot({ path: join(artifactDirectory, label + "-failure.png"), fullPage: true }).catch(() => {});
    console.error("[QA-CASE-FAIL] BPSC-ADMIN-01 | " + label + " | " + (error instanceof Error ? error.stack : String(error)));
    throw error;
  } finally {
    await context.close();
  }
}

const server = startServer();
let browser;
const results = [];
const failures = [];
try {
  await waitForServer(server);
  browser = await chromium.launch({ headless: true });
  for (const viewport of viewports) {
    try { results.push(await runAdminJourney(browser, viewport)); }
    catch (error) { failures.push({ viewport: viewport.label, error: error instanceof Error ? error.message : String(error) }); }
  }
} finally {
  if (browser) await browser.close();
  stopServer(server);
}
const summary = {
  suite: "QuantaEdge Admin assessment-course browser acceptance",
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
  summary.suite,
  "Base URL: " + baseUrl,
  "Viewports: " + summary.testedViewports,
  "Passed: " + summary.passed,
  "Failed: " + summary.failed,
  ...results.map(item => "PASS " + item.viewport + " " + item.elapsedMs + "ms"),
  ...failures.map(item => "FAIL " + item.viewport + ": " + item.error)
].join("\n") + "\n");
if (failures.length) throw new Error(failures.length + " Admin assessment browser viewport(s) failed. See " + join(artifactDirectory, "summary.json") + ".");
console.log("[QA-SUITE-PASS] QuantaEdge Admin assessment browser acceptance | " + results.length + "/" + results.length + " viewports.");
