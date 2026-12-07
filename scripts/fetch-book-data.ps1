param(
  [ValidateSet('extractions', 'visuals', 'training', 'archives', 'all')]
  [string]$Scope = 'extractions'
)

$ErrorActionPreference = 'Stop'

$include = switch ($Scope) {
  'extractions' { 'data/textbook-extractions/**' }
  'visuals' { 'data/textbook-visuals/**,data/textbook-visual-candidates-v3/**,data/textbook-content-pipeline/**' }
  'training' { 'data/ai-training/datasets/*.jsonl' }
  'archives' { 'data/TRE-Papres/sources/**,data/TRE-4_PYQ.zip,*.zip' }
  'all' { 'data/textbook-extractions/**,data/textbook-visuals/**,data/textbook-visual-candidates-v3/**,data/textbook-content-pipeline/**,data/ai-training/datasets/*.jsonl,data/TRE-Papres/sources/**,data/TRE-4_PYQ.zip,*.zip' }
}

Write-Host "Pulling Git LFS book data for scope '$Scope' ($include)..."
git -c lfs.fetchexclude="" lfs pull --include="$include"
if ($LASTEXITCODE -ne 0) {
  throw "git lfs pull failed with exit code $LASTEXITCODE"
}
