"""Apply source-page-verified fixes to known TRE extraction defects.

These corrections repair alignment and completeness only. They never approve source wording,
answers, Hindi OCR, explanations, or release readiness.
"""
from __future__ import annotations

import copy
import hashlib
import json
from pathlib import Path
from typing import Any

REPO_ROOT = Path(__file__).resolve().parents[1]
DEFAULT_CORRECTIONS_PATH = REPO_ROOT / "data" / "TRE-Papres" / "question-corrections.json"
EXPECTED_SERIES = {"TRE 1.0": "A", "TRE 2.0": "A", "TRE 3.0": "E"}
SUPPORTED_SCHEMA = "quantaedge.tre-source-question-corrections.v1"


class SourceCorrectionError(ValueError):
    """Raised when a source correction no longer matches its verified PDF/inventory."""


def file_sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def load_source_corrections(
    path: Path | str = DEFAULT_CORRECTIONS_PATH,
) -> tuple[dict[str, Any], str]:
    correction_path = Path(path)
    try:
        raw = correction_path.read_bytes()
        registry = json.loads(raw.decode("utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise SourceCorrectionError(
            f"Could not load source corrections at {correction_path}: {exc}"
        ) from exc

    if not isinstance(registry, dict) or registry.get("schema") != SUPPORTED_SCHEMA:
        raise SourceCorrectionError("Unsupported TRE source-correction schema.")
    if not isinstance(registry.get("corrections"), list):
        raise SourceCorrectionError("TRE source-correction registry must contain a corrections list.")
    if not isinstance(registry.get("source_papers"), list):
        raise SourceCorrectionError("TRE source-correction registry must identify its source papers.")

    papers: dict[str, dict[str, Any]] = {}
    for paper in registry["source_papers"]:
        if not isinstance(paper, dict):
            raise SourceCorrectionError("Source-paper correction entry must be an object.")
        cycle = str(paper.get("cycle") or "").strip()
        if cycle not in EXPECTED_SERIES:
            raise SourceCorrectionError(f"Unexpected source-correction cycle: {cycle!r}.")
        if cycle in papers:
            raise SourceCorrectionError(f"Duplicate source-paper correction identity for {cycle}.")
        series = str(paper.get("booklet_series") or "").strip().upper()
        if series != EXPECTED_SERIES[cycle]:
            raise SourceCorrectionError(
                f"{cycle} source correction is for series {series!r}; expected {EXPECTED_SERIES[cycle]!r}."
            )
        sha = str(paper.get("source_pdf_sha256") or "").lower()
        if len(sha) != 64 or any(ch not in "0123456789abcdef" for ch in sha):
            raise SourceCorrectionError(f"{cycle} correction source must have a SHA-256.")
        papers[cycle] = paper

    seen: set[tuple[str, str]] = set()
    for correction in registry["corrections"]:
        if not isinstance(correction, dict):
            raise SourceCorrectionError("Each source correction must be an object.")
        cycle = str(correction.get("cycle") or "").strip()
        question_number = str(correction.get("source_question_number") or "").strip()
        correction_id = str(correction.get("correction_id") or "").strip()
        identity = (cycle, question_number)
        if cycle not in papers or not question_number or not correction_id:
            raise SourceCorrectionError("A source correction is missing its cycle, question number or ID.")
        if identity in seen:
            raise SourceCorrectionError(
                f"Multiple source corrections target {cycle} question {question_number}."
            )
        seen.add(identity)
        patch = correction.get("patch")
        if not isinstance(patch, dict):
            raise SourceCorrectionError(f"{correction_id} must contain a patch object.")
        if not isinstance(correction.get("source_pages"), list) or not correction["source_pages"]:
            raise SourceCorrectionError(f"{correction_id} must record at least one source PDF page.")

    return registry, hashlib.sha256(raw).hexdigest()


def _deep_merge(target: dict[str, Any], patch: dict[str, Any]) -> None:
    for key, value in patch.items():
        if isinstance(value, dict) and isinstance(target.get(key), dict):
            _deep_merge(target[key], value)
        else:
            target[key] = copy.deepcopy(value)


def apply_source_question_corrections(
    inventory: dict[str, Any],
    corrections_path: Path | str = DEFAULT_CORRECTIONS_PATH,
) -> dict[str, Any]:
    """Apply source-hash-guarded patches by exact source question identity, idempotently."""
    if not isinstance(inventory, dict) or inventory.get("schema") != "quantaedge.tre-question-source-inventory.v1":
        raise SourceCorrectionError("Cannot apply TRE source corrections to an unsupported inventory.")
    registry, correction_sha256 = load_source_corrections(corrections_path)
    papers = inventory.get("papers")
    if not isinstance(papers, dict):
        raise SourceCorrectionError("TRE source inventory is missing its papers map.")

    for paper_meta in registry["source_papers"]:
        cycle = str(paper_meta["cycle"])
        paper = papers.get(cycle)
        if not isinstance(paper, dict):
            raise SourceCorrectionError(f"Source correction paper {cycle} is absent from the inventory.")
        actual_sha = str((paper.get("source_file") or {}).get("sha256") or "").lower()
        expected_sha = str(paper_meta["source_pdf_sha256"]).lower()
        if actual_sha != expected_sha:
            raise SourceCorrectionError(
                f"{cycle} source PDF hash changed; refusing corrections tied to {expected_sha}."
            )

    applied: list[str] = []
    for correction in registry["corrections"]:
        cycle = str(correction["cycle"])
        question_number = str(correction["source_question_number"])
        correction_id = str(correction["correction_id"])
        paper = papers[cycle]
        questions = paper.get("questions")
        if not isinstance(questions, list):
            raise SourceCorrectionError(f"{cycle} question inventory is missing its questions list.")
        matches = [
            question for question in questions
            if str(question.get("source_question_number")) == question_number
        ]
        if len(matches) != 1:
            raise SourceCorrectionError(
                f"{cycle} source question {question_number} resolved to {len(matches)} rows; expected exactly one."
            )
        question = matches[0]
        _deep_merge(question, correction["patch"])

        # A correction is traceable even after the patch is re-applied or the inventory is
        # regenerated. It is never an approval: all relevant source-review flags remain.
        question["source_correction"] = {
            "correction_id": correction_id,
            "registry_sha256": correction_sha256,
            "source_pages": correction["source_pages"],
            "reason": correction.get("reason", ""),
            "status": "APPLIED_REQUIRES_HUMAN_REVIEW",
        }
        flags = list(question.get("review_flags") or [])
        flags = [flag for flag in flags if flag not in {
            "OPTIONS_NEED_REVIEW_EN", "OPTIONS_NEED_REVIEW_HI"
        }]
        options_complete = True
        for language in ("en", "hi"):
            variant = (question.get("source_variants") or {}).get(language)
            option_rows = variant.get("options") if isinstance(variant, dict) else None
            if not isinstance(option_rows, list) or len(option_rows) < 4:
                options_complete = False
        if not options_complete:
            flags.append("OPTIONS_NEED_REVIEW_AFTER_SOURCE_CORRECTION")
        if correction_id == "TRE1-GS-Q2-MATH-PRODUCT":
            flags.append("MATH_STEM_RECONSTRUCTED_FROM_SOURCE_PAGE_REQUIRES_HUMAN_REVIEW")
        if correction_id in {
            "TRE1-GS-Q4-RESTORE-MISSING-COLUMN-QUESTION",
            "TRE1-GS-Q25-RESTORE-THERMAL-PROJECT-OPTIONS",
        }:
            flags.append("SOURCE_QUESTION_IDENTITY_CORRECTED_FROM_PAGE_IMAGE")
        question["review_flags"] = list(dict.fromkeys(flags))
        question.setdefault("question_review_status", "PENDING_HUMAN_REVIEW")
        question["question_review_status"] = "PENDING_HUMAN_REVIEW"
        applied.append(correction_id)

    inventory["source_corrections"] = {
        "registry_path": "data/TRE-Papres/question-corrections.json",
        "registry_sha256": correction_sha256,
        "applied_correction_ids": applied,
        "status": "APPLIED_REQUIRES_HUMAN_REVIEW",
    }
    inventory["publication_state"] = "SOURCE_INVENTORY_ONLY_NOT_READY_FOR_STUDENT_DELIVERY"
    return inventory
