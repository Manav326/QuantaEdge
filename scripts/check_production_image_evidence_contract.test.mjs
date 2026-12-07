import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const workflowPath = new URL('../.github/workflows/ci.yml', import.meta.url);
const workflow = readFileSync(fileURLToPath(workflowPath), 'utf8').replace(/\r\n/g, '\n');
const changesJob = workflow.match(/\n  changes:\n[\s\S]*?\n  build-android-apk:/)?.[0] ?? '';
const releaseJob = workflow.match(/\n  production-release-evidence:\n[\s\S]*$/)?.[0] ?? '';

test('changes job exports the image-build decision consumed by release evidence', () => {
  assert.ok(changesJob, 'CI workflow must retain its affected-component changes job.');
  assert.match(
    changesJob,
    /^\s{6}images:\s+\$\{\{\s*steps\.detect\.outputs\.images\s*\}\}\s*$/m,
    'changes.outputs.images must be wired to the detect step output.'
  );
  assert.match(
    changesJob,
    /echo "images=\$all" >> "\$GITHUB_OUTPUT"/,
    'The detect step must write the images decision to GITHUB_OUTPUT.'
  );
});

test('main pushes mark the complete four-service image set as rebuilt', () => {
  assert.match(changesJob, /if \[ "\$EVENT_NAME" = "push" \]; then all=true; fi/);
  assert.match(
    changesJob,
    /if \[ "\$all" = "true" \]; then api=true; web=true; admin=true; people=true; content=true; fi/,
    'The all-images decision must enable API, web, Admin and People Operations builds.'
  );
  assert.match(
    releaseJob,
    /IMAGES_BUILT:\s+\$\{\{\s*needs\.changes\.outputs\.images\s*\}\}/,
    'Release evidence must consume the declared changes.outputs.images value.'
  );
});

test('deployment selects the tested SHA when this run rebuilt images', () => {
  const deployWorkflow = readFileSync(
    fileURLToPath(new URL('../.github/workflows/deploy.yml', import.meta.url)),
    'utf8'
  ).replace(/\r\n/g, '\n');
  assert.match(
    deployWorkflow,
    /images_built_this_run="\$\(python - "\$evidence" <<'PY'[\s\S]*?value=evidence\.get\("images_built_this_run"\)[\s\S]*?print\("true" if value else "false"\)/,
    'Deployment must read the recorded image-build decision from the verified evidence.'
  );
  assert.match(
    deployWorkflow,
    /if \[\[ "\$images_built_this_run" == "true" \]\]; then[\s\S]*?expected_image_source="\$target_sha"[\s\S]*?else[\s\S]*?expected_image_source="\$\(git log/,
    'A freshly rebuilt image set must be deployed from the exact tested SHA; reuse-only runs must resolve the latest image-input SHA.'
  );
  assert.match(
    deployWorkflow,
    /image_sha!=expected_image_sha/,
    'Deployment must still reject stale or mismatched image evidence.'
  );
});

test('production image metadata uses the full commit SHA tag for every service', () => {
  assert.ok(releaseJob, 'CI workflow must retain its production release-evidence job.');
  const shaTagDefinitions = workflow.match(/type=sha,format=long,prefix=sha-/g) ?? [];
  assert.equal(
    shaTagDefinitions.length,
    4,
    'API, web, Admin and People Operations must all publish the same full-SHA tag format.'
  );
  assert.match(
    releaseJob,
    /image_source_sha="\$TESTED_SHA"/,
    'When this run builds the images, evidence must point at the exact tested commit.'
  );
  assert.match(
    releaseJob,
    /docker manifest inspect "\$image"/,
    'Evidence must verify each service manifest before it is released.'
  );
});
