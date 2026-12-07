param(
  [switch]$ExecuteMigration
)

$ErrorActionPreference = 'Stop'

$gitAttributes = @'
# Keep code, schemas, final structured lessons (data/structured-lessons/**), and
# structured paper JSONs (data/TRE-Papres/*.json) as lightweight standard Git files.
# Store heavy book/visual/extraction/training/raw-PDF/archive payloads in Git LFS so
# plain `git clone` (via .lfsconfig fetchexclude) never downloads them implicitly.
data/textbook-visual-candidates-v3/** filter=lfs diff=lfs merge=lfs -text
data/textbook-visuals/** filter=lfs diff=lfs merge=lfs -text
data/textbook-extractions/** filter=lfs diff=lfs merge=lfs -text
data/textbook-content-pipeline/** filter=lfs diff=lfs merge=lfs -text
data/ai-training/datasets/*.jsonl filter=lfs diff=lfs merge=lfs -text
data/TRE-Papres/sources/** filter=lfs diff=lfs merge=lfs -text
data/TRE-4_PYQ.zip filter=lfs diff=lfs merge=lfs -text
*.zip filter=lfs diff=lfs merge=lfs -text
'@

$includePatterns = @(
  'data/textbook-visual-candidates-v3/**',
  'data/textbook-visuals/**',
  'data/textbook-extractions/**',
  'data/textbook-content-pipeline/**',
  'data/ai-training/datasets/*.jsonl',
  'data/TRE-Papres/sources/**',
  'data/TRE-4_PYQ.zip',
  '*.zip'
) -join ','

if (-not $ExecuteMigration) {
  Write-Host "DRY RUN: This script will:"
  Write-Host "  1. Write .gitattributes for LFS book/visual/raw-archive paths"
  Write-Host "  2. Run: git lfs migrate import --everything --include=""$includePatterns"""
  Write-Host "  3. Run: git reflog expire --expire=now --all; git gc --prune=now --aggressive"
  Write-Host ""
  Write-Host "Re-run with -ExecuteMigration when ready (after committing your code changes)."
  Write-Host "Afterwards, push LFS objects & rewritten history and remove automation/textbook-pipeline-state:"
  Write-Host "  git lfs push --all origin main"
  Write-Host "  git push --force origin main"
  Write-Host "  git push origin --delete automation/textbook-pipeline-state"
  exit 0
}

Set-Content -Path .gitattributes -Value $gitAttributes -Encoding UTF8
git add .gitattributes
git commit -m "chore(repo): track heavy book and raw archive assets in Git LFS"

git lfs migrate import --everything --include="$includePatterns"
git reflog expire --expire=now --all
git gc --prune=now --aggressive
git lfs prune

Write-Host "Migration complete. Next steps (will rewrite remote history):"
Write-Host "  git lfs push --all origin main"
Write-Host "  git push --force origin main"
Write-Host "  git push origin --delete automation/textbook-pipeline-state"
