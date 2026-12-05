#!/usr/bin/env python3
"""Reconcile source-bound terminal Layers 6–8 checkpoints without model inference."""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path
from typing import Any

# Direct execution sets sys.path[0] to scripts/, not the repository root.
REPO_ROOT = Path(__file__).resolve().parents[1]
if str(REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(REPO_ROOT))

from scripts.plan_textbook_layers_6_8_matrix import plan_sources
from scripts.quantaedge_layers_6_8 import (
    LESSON_CONTRACT_VERSION,
    PROMPT_VERSION,
    bind_layer5_evidence_to_visual_candidates,
    benchmark_report,
    load_layer5_evidence,
    load_source,
    load_visual_candidates,
    segments_for,
    sha,
    sha_file,
)


TERMINAL_SEGMENT_STATES = {"COMPLETE", "UNRESOLVED_SOURCE_TEXT"}


def audit_source(repo: Path, source_row: dict[str, Any], model: str) -> dict[str, Any]:
    grade = int(source_row["class_no"])
    book_id = str(source_row["book_id"])
    result: dict[str, Any] = {
        "class_no": grade,
        "source_book_id": book_id,
        "book_slug": source_row["book_slug"],
        "status": "INCOMPLETE",
        "terminal": False,
        "reason": "",
        "segments_total": 0,
        "segments_terminal": 0,
        "publication_allowed": False,
        "human_review_required": True,
    }
    try:
        source = load_source(repo, grade, book_id)
        ledger_path, _ledger, layer5_by_page = load_layer5_evidence(repo, source)
        layer5_sha = sha_file(ledger_path)
        source["layer5_ledger_path"] = ledger_path.relative_to(repo).as_posix()
        source["layer5_ledger_sha256"] = layer5_sha
        source["layer5_visual_evidence_count"] = sum(len(rows) for rows in layer5_by_page.values())

        report = benchmark_report(repo, None, model)
        segments = segments_for(source["pages"], 2, 5000)
        visuals_by_segment, visual_fingerprint = load_visual_candidates(repo, source, segments)
        bind_layer5_evidence_to_visual_candidates(visuals_by_segment, layer5_by_page)

        expected_fingerprint = sha(json.dumps({
            "source_pdf_sha256": source["source_pdf_sha256"],
            "visual_fingerprint": visual_fingerprint,
            "manifest_sha256": sha_file(source["manifest_path"]),
            "pages_sha256": sha_file(source["text_path"]),
            "layer5_coverage_ledger_sha256": layer5_sha,
            "benchmark_report_sha256": sha(json.dumps(report, sort_keys=True)),
            "model": model,
            "prompt": PROMPT_VERSION,
            "lesson_contract_version": LESSON_CONTRACT_VERSION,
            "max_pages_per_segment": 2,
            "max_context_chars": 5000,
            "generation_parameters": {
                "temperature": 0.1, "num_ctx": 8192, "num_predict": 3072,
            },
        }, sort_keys=True))

        slug = re.sub(r"[^A-Za-z0-9._-]", "-", model)
        outdir = (
            ledger_path.parent / "layers-6-8"
            / f"{slug}-sha{source['source_pdf_sha256'][:8]}-v5"
        )
        checkpoint_path = outdir / "generation-checkpoints.v1.json"
        manifest_path = outdir / "layers-6-8-run-manifest.v1.json"
        if not checkpoint_path.is_file() or not manifest_path.is_file():
            result["reason"] = "matching generation checkpoint or run manifest is missing"
            return result

        checkpoint = json.loads(checkpoint_path.read_text(encoding="utf-8"))
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
        if checkpoint.get("schema_version") != "quantaedge.layers-6-8-checkpoint.v1":
            result["reason"] = "checkpoint schema mismatch"
            return result
        if checkpoint.get("source_book_id") != book_id or checkpoint.get("source_pdf_sha256") != source["source_pdf_sha256"]:
            result["reason"] = "checkpoint source book or PDF hash mismatch"
            return result
        if checkpoint.get("model") != model or manifest.get("model") != model:
            result["reason"] = "checkpoint model does not match the requested model"
            return result
        if checkpoint.get("input_fingerprint") != expected_fingerprint or manifest.get("input_fingerprint") != expected_fingerprint:
            result["reason"] = "checkpoint fingerprint is stale against the current source, Layer 5 evidence, visuals or benchmark"
            return result
        if manifest.get("source_book_id") != book_id or manifest.get("source_pdf_sha256") != source["source_pdf_sha256"]:
            result["reason"] = "run manifest source identity mismatch"
            return result
        if manifest.get("publication_allowed") is not False or manifest.get("human_review_required") is not True:
            result["reason"] = "review-only or publication guard is missing"
            return result

        saved = checkpoint.get("segments")
        if not isinstance(saved, dict):
            result["reason"] = "checkpoint segments are missing or malformed"
            return result
        expected_ids = {segment["segment_id"] for segment in segments}
        if set(saved) != expected_ids:
            result["reason"] = "checkpoint segment identity set is incomplete or contains unknown segments"
            return result
        terminal_ids = {
            segment_id for segment_id, item in saved.items()
            if isinstance(item, dict)
            and item.get("status") in TERMINAL_SEGMENT_STATES
        }
        invalid_hashes = [
            segment["segment_id"]
            for segment in segments
            if (
                not isinstance(saved.get(segment["segment_id"]), dict)
                or saved[segment["segment_id"]].get("segment_sha256") != segment["segment_sha256"]
            )
        ]
        if invalid_hashes:
            result["reason"] = "one or more segment fingerprints no longer match the source"
            return result
        pending = sorted(expected_ids - terminal_ids)
        if pending:
            result.update({
                "reason": "retryable or unprocessed segments remain",
                "segments_total": len(expected_ids),
                "segments_terminal": len(terminal_ids),
                "pending_segments": pending,
                "checkpoint_path": checkpoint_path.relative_to(repo).as_posix(),
            })
            return result

        result.update({
            "status": "TERMINAL_REVIEW_REQUIRED",
            "terminal": True,
            "reason": "all source-bound segments are terminal; chapter mapping and generated drafts still require human review",
            "segments_total": len(expected_ids),
            "segments_terminal": len(terminal_ids),
            "pending_segments": [],
            "overall_status": manifest.get("overall_status"),
            "unresolved_source_pages": manifest.get("unresolved_source_pages", []),
            "unresolved_chapter_segments": manifest.get("unresolved_chapter_segments", []),
            "checkpoint_path": checkpoint_path.relative_to(repo).as_posix(),
            "run_manifest_path": manifest_path.relative_to(repo).as_posix(),
        })
        return result
    except (OSError, ValueError, RuntimeError, KeyError, TypeError, json.JSONDecodeError) as exc:
        result["reason"] = f"source-bound audit failed closed: {type(exc).__name__}: {exc}"
        return result


def reconcile(repo: Path, class_scope: str, model: str, *, source_book_id: str = "all") -> dict[str, Any]:
    rows = plan_sources(class_scope, source_book_id)
    books = [audit_source(repo.resolve(), row, model) for row in rows]
    terminal_count = sum(bool(row["terminal"]) for row in books)
    return {
        "schema_version": "quantaedge.textbook-layers-6-8-matrix-reconciliation.v1",
        "class_scope": class_scope,
        "generation_model": model,
        "source_books_total": len(books),
        "source_books_terminal": terminal_count,
        "source_books_pending": len(books) - terminal_count,
        "all_terminal": terminal_count == len(books),
        "publication_allowed": False,
        "human_review_required": True,
        "books": books,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo-root", type=Path, default=Path.cwd())
    parser.add_argument("--class-no", choices=("all", "6", "7", "8"), default="all")
    parser.add_argument("--model", required=True)
    parser.add_argument("--source-book-id", default="all")
    parser.add_argument("--json-out", type=Path)
    args = parser.parse_args(argv)
    try:
        result = reconcile(args.repo_root, args.class_no, args.model, source_book_id=args.source_book_id)
        payload = json.dumps(result, ensure_ascii=False, indent=2)
        if args.json_out:
            args.json_out.parent.mkdir(parents=True, exist_ok=True)
            args.json_out.write_text(payload + "\n", encoding="utf-8")
        print(payload)
        return 0 if result["all_terminal"] else 10
    except (OSError, ValueError, RuntimeError) as exc:
        print(f"Layers 6–8 reconciliation stopped safely: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
