#!/usr/bin/env bash
set -euo pipefail

SCOPE="${1:-extractions}"
case "$SCOPE" in
  extractions)
    INCLUDE="data/textbook-extractions/**"
    ;;
  visuals)
    INCLUDE="data/textbook-visuals/**,data/textbook-visual-candidates-v3/**,data/textbook-content-pipeline/**"
    ;;
  training)
    INCLUDE="data/ai-training/datasets/*.jsonl"
    ;;
  archives)
    INCLUDE="data/TRE-Papres/sources/**,data/TRE-4_PYQ.zip,*.zip"
    ;;
  all)
    INCLUDE="data/textbook-extractions/**,data/textbook-visuals/**,data/textbook-visual-candidates-v3/**,data/textbook-content-pipeline/**,data/ai-training/datasets/*.jsonl,data/TRE-Papres/sources/**,data/TRE-4_PYQ.zip,*.zip"
    ;;
  *)
    echo "Usage: $0 [extractions|visuals|training|archives|all]" >&2
    exit 2
    ;;
esac

echo "Pulling Git LFS book data for scope '$SCOPE' ($INCLUDE)..."
git -c lfs.fetchexclude="" lfs pull --include="$INCLUDE"
