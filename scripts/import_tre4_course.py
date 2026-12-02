#!/usr/bin/env python3
"""Import BPSC TRE Computer Science previous-year papers into QuantaEdge while preserving the database lifecycle.

Default mode is a dry run. --apply creates/reuses the source-owned ASSESSMENT course, DRAFT
assessments, DRAFT test packs and, on first import, a DRAFT release. The importer never approves
questions, publishes assessments/packs, approves a release, approves the origin release, or creates
or publishes a Marketplace offer. With explicit --submit-for-review, it may transition an existing
DRAFT release to IN_QUALITY_REVIEW only after the database publish-readiness gate passes.
Question/answer review, assessment publication, HRMS quality approval, origin approval and
Marketplace offer transitions use their own supported workflows. Existing non-DRAFT releases are
immutable to this importer.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import Any
from urllib.parse import urlparse

sys.path.insert(0, str(Path(__file__).resolve().parent))
from tre_source_corrections import apply_source_question_corrections, load_source_corrections

REPO_ROOT = Path(__file__).resolve().parents[1]
DEFAULT_ARCHIVE = REPO_ROOT / "data" / "TRE-4_PYQ.zip"
DEFAULT_REGISTER = REPO_ROOT / "data" / "TRE-Papres" / "source-register.json"
DEFAULT_ANSWER_KEYS = REPO_ROOT / "data" / "TRE-Papres" / "answer-keys.json"
DEFAULT_SOURCE_CORRECTIONS = REPO_ROOT / "data" / "TRE-Papres" / "question-corrections.json"
DEFAULT_EXPLANATIONS = REPO_ROOT / "data" / "TRE-Papres" / "explanations.json"
EXPECTED_ANSWER_KEY_SERIES = {"TRE 1.0": "A", "TRE 2.0": "A", "TRE 3.0": "E"}
EXPECTED_ANSWER_KEY_IDENTITIES = {
    "TRE 1.0": {str(number) for number in range(1, 121)},
    "TRE 2.0": {str(number) for number in range(1, 151)},
    "TRE 3.0": (
        {f"E-{number}" for number in range(1, 9)}
        | {f"H-{number}" for number in range(9, 31)}
        | {str(number) for number in range(31, 151)}
    ),
}
COURSE_VERSION = "BPSC-TRE-CS-PYQ-SERIES"
COURSE_CODE_SUFFIX = "BPSC_TRE_CS_PYQ_SERIES"
COURSE_TITLE = "BPSC TRE Computer Science — Previous-Year Practice Series"
COURSE_TYPE_CODE = "ASSESSMENT"
PACKAGE_VERSION = "1.0.0"
EXPECTED_QUESTIONS = {"TRE 1.0": 120, "TRE 2.0": 150, "TRE 3.0": 150}
EXPECTED_SOURCE_IDENTITIES = {
    "TRE 1.0": {
        "GENERAL_STUDIES": {str(n) for n in range(1, 41)},
        "COMPUTER_SCIENCE": {str(n) for n in range(41, 121)},
    },
    "TRE 2.0": {
        "LANGUAGE_QUALIFYING": {str(n) for n in range(1, 31)},
        "GENERAL_STUDIES": {str(n) for n in range(31, 71)},
        "COMPUTER_SCIENCE": {str(n) for n in range(71, 151)},
    },
    "TRE 3.0": {
        # Preserve all 30 qualifying-language items present in the extracted TRE 3.0 booklet.
        "LANGUAGE_QUALIFYING": {f"E-{n}" for n in range(1, 9)} | {f"H-{n}" for n in range(9, 31)},
        "GENERAL_STUDIES": {str(n) for n in range(31, 71)},
        "COMPUTER_SCIENCE": {str(n) for n in range(71, 151)},
    },
}
PACKAGE_IDS = {
    # Kept stable because migration V199 validates these source-package IDs.
    # They are scoped to the new course_id and do not link to the rejected TRE4 graph.
    "TRE 1.0": "tre4-bpsc-tre-1-0-computer-science",
    "TRE 2.0": "tre4-bpsc-tre-2-0-computer-science",
    "TRE 3.0": "tre4-bpsc-tre-3-0-computer-science",
}
SECTION_POLICY = {
    "GENERAL_STUDIES": "SCORED",
    "COMPUTER_SCIENCE": "SCORED",
    "LANGUAGE_QUALIFYING": "QUALIFYING_ONLY",
}



def validate_answer_key_registry(registry: dict[str, Any]) -> None:
    """Fail closed unless final keys cover the exact supplied booklet identities and series."""
    if not isinstance(registry, dict) or registry.get("schema") != "quantaedge.bpsc-final-answer-keys.v1":
        raise ImportErrorSafe("Answer-key registry schema is missing or unsupported.")
    cycles = registry.get("cycles")
    if not isinstance(cycles, list):
        raise ImportErrorSafe("Answer-key registry must contain a cycles list.")
    by_cycle: dict[str, dict[str, Any]] = {}
    for paper in cycles:
        if not isinstance(paper, dict):
            raise ImportErrorSafe("Answer-key registry cycle entry must be an object.")
        cycle = str(paper.get("cycle") or "").strip()
        if cycle not in EXPECTED_ANSWER_KEY_IDENTITIES:
            raise ImportErrorSafe(f"Unexpected answer-key cycle: {cycle!r}.")
        if cycle in by_cycle:
            raise ImportErrorSafe(f"Answer-key registry contains duplicate cycle {cycle}.")
        if paper.get("adopted_as_final") is not True:
            raise ImportErrorSafe(f"{cycle} answer key has not been adopted as final.")
        if "FINAL" not in str(paper.get("answer_key_document_status") or "").upper():
            raise ImportErrorSafe(f"{cycle} answer-key source is not identified as a final key.")
        expected_series = EXPECTED_ANSWER_KEY_SERIES[cycle]
        actual_series = str(paper.get("booklet_series") or "").strip().upper()
        if actual_series != expected_series:
            raise ImportErrorSafe(
                f"{cycle} answer key is for booklet series {actual_series!r}; "
                f"the supplied source contract requires {expected_series!r}."
            )
        answers = paper.get("answers")
        if not isinstance(answers, dict):
            raise ImportErrorSafe(f"{cycle} answer-key map must be an object.")
        actual = {str(question_number) for question_number in answers}
        expected = EXPECTED_ANSWER_KEY_IDENTITIES[cycle]
        if actual != expected:
            missing = sorted(expected - actual)
            extra = sorted(actual - expected)
            raise ImportErrorSafe(
                f"{cycle} final answer key does not cover the exact booklet identities; "
                f"missing={missing[:12]}, extra={extra[:12]}."
            )
        for question_number, answer in answers.items():
            if str(answer).upper() not in {"A", "B", "C", "D", "E", "DELETED"}:
                raise ImportErrorSafe(
                    f"{cycle} question {question_number} has invalid final-key value {answer!r}."
                )
        source_url = str(paper.get("answer_key_source_url") or "").strip()
        parsed = urlparse(source_url)
        if parsed.scheme not in {"http", "https"} or not parsed.netloc:
            raise ImportErrorSafe(f"{cycle} final answer key is missing its source URL.")
        by_cycle[cycle] = paper
    missing_cycles = sorted(set(EXPECTED_ANSWER_KEY_IDENTITIES) - set(by_cycle))
    if missing_cycles:
        raise ImportErrorSafe(f"Answer-key registry is missing cycles: {missing_cycles}.")


def load_answer_key_registry(path: Path | str = DEFAULT_ANSWER_KEYS) -> dict[str, Any]:
    """Load and validate the immutable, provenance-bearing final BPSC answer-key register."""
    key_path = Path(path)
    try:
        registry = json.loads(key_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise ImportErrorSafe(f"Could not read the final answer-key registry at {key_path}: {exc}") from exc
    validate_answer_key_registry(registry)
    return registry


def load_explanation_registry(path: Path | str = DEFAULT_EXPLANATIONS) -> tuple[dict[str, Any], str]:
    """Load concise bilingual solution proposals with source/key binding and review state."""
    explanation_path = Path(path)
    try:
        raw = explanation_path.read_bytes()
        registry = json.loads(raw.decode("utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise ImportErrorSafe(f"Could not read the PYQ explanation registry at {explanation_path}: {exc}") from exc
    if not isinstance(registry, dict) or registry.get("schema") != "quantaedge.bpsc-pyq-explanations.v1":
        raise ImportErrorSafe("Unsupported BPSC PYQ explanation registry schema.")
    entries = registry.get("entries")
    if not isinstance(entries, list):
        raise ImportErrorSafe("BPSC PYQ explanation registry must contain an entries list.")
    seen: set[tuple[str, str, str]] = set()
    for entry in entries:
        if not isinstance(entry, dict):
            raise ImportErrorSafe("Each PYQ explanation entry must be an object.")
        cycle = str(entry.get("cycle") or "").strip()
        series = str(entry.get("booklet_series") or "").strip().upper()
        question_number = str(entry.get("source_question_number") or "").strip()
        identity = (cycle, series, question_number)
        if cycle not in EXPECTED_ANSWER_KEY_SERIES or series != EXPECTED_ANSWER_KEY_SERIES[cycle] or not question_number:
            raise ImportErrorSafe(f"PYQ explanation has an unsupported source identity: {identity!r}.")
        if identity in seen:
            raise ImportErrorSafe(f"Duplicate PYQ explanation for {cycle}/{series}/{question_number}.")
        seen.add(identity)
        source_hash = str(entry.get("source_pdf_sha256") or "").lower()
        if not re.fullmatch(r"[0-9a-f]{64}", source_hash):
            raise ImportErrorSafe(f"{cycle} question {question_number} explanation is missing a source PDF SHA-256.")
        answer = str(entry.get("final_key_answer") or "").strip().upper()
        if answer not in {"A", "B", "C", "D", "E"}:
            raise ImportErrorSafe(f"{cycle} question {question_number} explanation has an invalid final-key answer.")
        if entry.get("status") != "PROPOSED_PENDING_HUMAN_REVIEW":
            raise ImportErrorSafe(f"{cycle} question {question_number} explanation must remain review-pending.")
        if entry.get("solution_mode") not in {"DIRECT", "STEPWISE"}:
            raise ImportErrorSafe(f"{cycle} question {question_number} explanation has an invalid solution_mode.")
        texts = entry.get("explanation")
        if not isinstance(texts, dict) or not all(str(texts.get(lang) or "").strip() for lang in ("en", "hi")):
            raise ImportErrorSafe(f"{cycle} question {question_number} explanation must contain English and Hindi.")
        pages = entry.get("source_pages")
        if not isinstance(pages, dict) or any(not isinstance(pages.get(lang), int) or pages[lang] < 1 for lang in ("en", "hi")):
            raise ImportErrorSafe(f"{cycle} question {question_number} explanation must retain English and Hindi source pages.")
    return registry, hashlib.sha256(raw).hexdigest()


def explanation_for(
    registry: dict[str, Any],
    cycle: str,
    source_question_number: Any,
    source_pdf_sha256: str,
    answer_key: dict[str, Any],
) -> dict[str, Any] | None:
    """Return a proposal only when source hash, booklet series and final-key letter all match."""
    series = str(answer_key.get("booklet_series") or "").strip().upper()
    question_number = str(source_question_number).strip()
    matches = [
        entry for entry in registry.get("entries", [])
        if entry.get("cycle") == cycle
        and str(entry.get("booklet_series") or "").strip().upper() == series
        and str(entry.get("source_question_number") or "").strip() == question_number
    ]
    if len(matches) > 1:
        raise ImportErrorSafe(f"Multiple explanation proposals match {cycle}/{series}/{question_number}.")
    if not matches:
        return None
    entry = matches[0]
    if str(entry.get("source_pdf_sha256") or "").lower() != str(source_pdf_sha256 or "").lower():
        raise ImportErrorSafe(f"{cycle} question {question_number} explanation belongs to a different source PDF.")
    if str(entry.get("final_key_answer") or "").upper() != str(answer_key.get("answer") or "").upper():
        raise ImportErrorSafe(f"{cycle} question {question_number} explanation does not match the adopted final key.")
    if answer_key.get("adopted_as_final") is not True or str(answer_key.get("answer") or "").upper() == "DELETED":
        raise ImportErrorSafe(f"{cycle} question {question_number} cannot receive an explanation for a deleted/unadopted key.")
    return entry


def final_answer_key_for(
    registry: dict[str, Any], cycle: str, source_question_number: Any, booklet_series: str
) -> dict[str, Any]:
    """Resolve a key only when cycle, source question identity and booklet series all match."""
    validate_answer_key_registry(registry)
    matches = [paper for paper in registry["cycles"] if paper.get("cycle") == cycle]
    if len(matches) != 1:
        raise ImportErrorSafe(f"Expected exactly one final answer-key source for {cycle}; found {len(matches)}.")
    paper = matches[0]
    if str(booklet_series or "").strip().upper() != str(paper["booklet_series"]).upper():
        raise ImportErrorSafe(
            f"{cycle} source booklet series {booklet_series!r} does not match final key series "
            f"{paper['booklet_series']!r}; refusing positional or cross-series answer mapping."
        )
    question_number = str(source_question_number).strip()
    if question_number not in paper["answers"]:
        raise ImportErrorSafe(
            f"{cycle} question identity {question_number!r} has no final-key entry; no answer was guessed."
        )
    answer = str(paper["answers"][question_number]).upper()
    return {
        "answer": answer,
        "question_number": question_number,
        "cycle": cycle,
        "booklet_series": paper["booklet_series"],
        "document_title": paper["answer_key_document_title"],
        "document_status": paper["answer_key_document_status"],
        "source_url": paper["answer_key_source_url"],
        "adopted_as_final": bool(paper["adopted_as_final"]),
        "note": str((paper.get("notes") or {}).get(question_number) or ""),
    }


class ImportErrorSafe(RuntimeError):
    """Raised for an incomplete source bundle or a conflicting existing course."""


def sha256_json(value: Any) -> str:
    canonical = json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def norm_text(value: Any) -> str:
    """Trim only empty boundary lines, preserving code/formula indentation inside source text."""
    text = str(value or "").replace("\r\n", "\n").replace("\r", "\n")
    lines = text.split("\n")
    while lines and not lines[0].strip():
        lines.pop(0)
    while lines and not lines[-1].strip():
        lines.pop()
    return "\n".join(line.rstrip() for line in lines)


def validate_question_inventory(cycle: str, questions: list[dict[str, Any]]) -> None:
    expected = EXPECTED_SOURCE_IDENTITIES[cycle]
    actual: dict[str, set[str]] = {}
    seen_questions: set[str] = set()
    seen_keys: set[tuple[str, str]] = set()
    for index, question in enumerate(questions, 1):
        if not isinstance(question, dict):
            raise ImportErrorSafe(f"{cycle} source question {index} is not an object.")
        section = str(question.get("section_code") or "").strip().upper()
        source_number = str(question.get("source_question_number") or "").strip()
        if not section or not source_number:
            raise ImportErrorSafe(f"{cycle} source question {index} is missing section_code/source_question_number.")
        qid = str(question.get("question_id") or "").strip()
        if qid:
            if qid in seen_questions:
                raise ImportErrorSafe(f"{cycle} contains duplicate question_id {qid!r}.")
            seen_questions.add(qid)
        key = (section, source_number)
        if key in seen_keys:
            raise ImportErrorSafe(f"{cycle} contains duplicate source identity {section}/{source_number}.")
        seen_keys.add(key)
        actual.setdefault(section, set()).add(source_number)

    if set(actual) != set(expected):
        raise ImportErrorSafe(
            f"{cycle} section inventory differs from the source contract; "
            f"expected sections={sorted(expected)}, actual={sorted(actual)}."
        )
    for section, expected_ids in expected.items():
        actual_ids = actual.get(section, set())
        if actual_ids != expected_ids:
            missing = sorted(expected_ids - actual_ids)
            extra = sorted(actual_ids - expected_ids)
            raise ImportErrorSafe(
                f"{cycle}/{section} source identities do not reconcile; missing={missing[:12]}, extra={extra[:12]}."
            )


def expected_question_count(cycle: str) -> int:
    try:
        return EXPECTED_QUESTIONS[cycle]
    except KeyError as exc:
        raise ImportErrorSafe(f"Unexpected TRE cycle in source inventory: {cycle!r}") from exc

def validate_tre_hindi_ocr_preflight(papers: list[dict[str, Any]]) -> None:
    """Require the known SHREE-DEV Hindi regression question to be reconstructed before any DB write."""
    tre1 = next((paper for paper in papers if paper.get("cycle") == "TRE 1.0"), None)
    if not tre1:
        raise ImportErrorSafe("Source plan is missing TRE 1.0; Hindi OCR preflight cannot be verified.")
    question = next(
        (
            snapshot for snapshot in tre1.get("question_snapshots", [])
            if str(snapshot.get("source_question_number")) == "1"
        ),
        None,
    )
    expected = "तीन अंकों की कितनी संख्याएँ 5 से विभाज्य हैं?"
    prompt_i18n = question.get("prompt_i18n") if isinstance(question, dict) else None
    actual = " ".join(str((prompt_i18n or {}).get("hi") or "").split()) if isinstance(prompt_i18n, dict) else ""
    metadata = question.get("hindi_prompt_reconstruction") if isinstance(question, dict) else None
    if (
        actual != expected
        or not isinstance(metadata, dict)
        or metadata.get("method") != "TESSERACT_HINDI_OCR"
        or metadata.get("status") != "REQUIRES_HUMAN_REVIEW"
    ):
        raise ImportErrorSafe(
            "Refusing database writes because TRE 1.0 Hindi question 1 was not reconstructed from the SHREE-DEV source "
            "as expected. Install Tesseract with Hindi trained data, regenerate the inventory, visually verify the stem, "
            "then rerun. No database rows were written."
        )

    tre3 = next((paper for paper in papers if paper.get("cycle") == "TRE 3.0"), None)
    tre3_question = next(
        (
            snapshot for snapshot in (tre3 or {}).get("question_snapshots", [])
            if str(snapshot.get("source_question_number")) == "H-9"
        ),
        None,
    )
    tre3_prompts = tre3_question.get("prompt_i18n") if isinstance(tre3_question, dict) else None
    tre3_hindi = str((tre3_prompts or {}).get("hi") or "").strip() if isinstance(tre3_prompts, dict) else ""
    tre3_metadata = tre3_question.get("hindi_prompt_reconstruction") if isinstance(tre3_question, dict) else None
    if (
        len(re.findall(r"[\u0900-\u097F]", tre3_hindi)) < 4
        or not isinstance(tre3_metadata, dict)
        or tre3_metadata.get("method") != "TESSERACT_HINDI_OCR"
        or tre3_metadata.get("status") != "REQUIRES_HUMAN_REVIEW"
    ):
        raise ImportErrorSafe(
            "Refusing database writes because TRE 3.0 Hindi question H-9 is still an encoded legacy-font string. "
            "Regenerate the inventory with the corrected CIDFont/SHREE-DEV detection; no database rows were written."
        )

    tre3_stimulus = tre3_question.get("stimulus_i18n") if isinstance(tre3_question, dict) else None
    tre3_stimulus_hi = str((tre3_stimulus or {}).get("hi") or "").strip() if isinstance(tre3_stimulus, dict) else ""
    tre3_stimulus_metadata = tre3_question.get("hindi_stimulus_reconstruction") if isinstance(tre3_question, dict) else None
    if (
        len(re.findall(r"[\u0900-\u097F]", tre3_stimulus_hi)) < 20
        or not isinstance(tre3_stimulus_metadata, dict)
        or tre3_stimulus_metadata.get("method") != "TESSERACT_HINDI_OCR"
        or tre3_stimulus_metadata.get("status") != "REQUIRES_HUMAN_REVIEW"
    ):
        raise ImportErrorSafe(
            "Refusing database writes because the shared TRE 3.0 Hindi passage for H-9 is still legacy-encoded. "
            "Regenerate the source inventory and verify the whole passage before writing to the database."
        )


def source_pdf_url(register: dict[str, Any], cycle: str) -> str:
    matches = [item for item in register.get("sources", []) if item.get("cycle") == cycle]
    if len(matches) != 1:
        raise ImportErrorSafe(f"Expected one source-register row for {cycle}; found {len(matches)}.")
    url = str(matches[0].get("readable_pdf_url") or matches[0].get("readable_pdf_citation_url") or "").strip()
    parsed = urlparse(url)
    if parsed.scheme not in {"http", "https"} or not parsed.netloc:
        raise ImportErrorSafe(f"Missing valid source URL for {cycle}.")
    return url


def localized_variant(record: dict[str, Any], language: str) -> dict[str, Any] | None:
    variants = record.get("source_variants")
    if not isinstance(variants, dict):
        return None
    value = variants.get(language)
    return value if isinstance(value, dict) else None


def variant_prompt(variant: dict[str, Any] | None) -> str:
    if not variant:
        return ""
    return norm_text(variant.get("prompt_i18n") or variant.get("prompt_raw"))


def variant_options(variant: dict[str, Any] | None) -> dict[str, dict[str, Any]]:
    if not variant:
        return {}
    raw = variant.get("options")
    if not isinstance(raw, list):
        return {}
    result: dict[str, dict[str, Any]] = {}
    for option in raw:
        if not isinstance(option, dict):
            continue
        key = str(option.get("key") or "").strip().upper()
        label = norm_text(option.get("text_i18n") or option.get("raw_text") or option.get("text"))
        if key and label:
            result[key] = option
    return result


def build_question_snapshot(
    record: dict[str, Any],
    cycle: str,
    pdf_path: str,
    pdf_sha256: str,
    answer_key: dict[str, Any] | None = None,
    explanation_proposal: dict[str, Any] | None = None,
) -> dict[str, Any]:
    """Convert one source inventory row to the assessment engine's frozen snapshot contract."""
    en = localized_variant(record, "en")
    hi = localized_variant(record, "hi")
    prompts = {"en": variant_prompt(en), "hi": variant_prompt(hi)}
    prompts = {key: value for key, value in prompts.items() if value}
    prompt = prompts.get("en") or prompts.get("hi") or ""
    if not prompt:
        raw_variants = record.get("source_variants") or {}
        for variant in raw_variants.values():
            if isinstance(variant, dict) and variant_prompt(variant):
                prompt = variant_prompt(variant)
                break
    if not prompt:
        raise ImportErrorSafe(
            f"{cycle} question {record.get('source_question_number')} has no readable prompt; refusing to insert an empty question."
        )

    en_options = variant_options(en)
    hi_options = variant_options(hi)
    option_keys = list(en_options)
    option_keys.extend(key for key in hi_options if key not in en_options)
    options: list[dict[str, Any]] = []
    for sequence, key in enumerate(option_keys, 1):
        en_label = norm_text(en_options.get(key, {}).get("text_i18n") or en_options.get(key, {}).get("raw_text"))
        hi_label = norm_text(hi_options.get(key, {}).get("text_i18n") or hi_options.get(key, {}).get("raw_text"))
        text_i18n = {lang: label for lang, label in (("en", en_label), ("hi", hi_label)) if label}
        fallback = en_label or hi_label
        option: dict[str, Any] = {
            "option_key": key,
            "key": key,
            "label": fallback,
            "text_i18n": text_i18n,
            "is_correct": False,
            "sort_order": sequence,
        }
        source_option = en_options.get(key) or hi_options.get(key) or {}
        for field in ("content_kind", "code_line_indices", "math_line_indices", "source_code_preservation_notes"):
            if field in source_option:
                option[field] = source_option[field]
        hindi_source_option = hi_options.get(key) or {}
        if hindi_source_option.get("hindi_ocr_status"):
            # This marker is set only when OCR text was actually selected instead of a canonical option.
            option["hindi_ocr_reconstruction"] = {
                "method": "TESSERACT_HINDI_OCR",
                "status": "REQUIRES_HUMAN_REVIEW",
                "raw_legacy_text": norm_text(hindi_source_option.get("raw_text")),
                "source_location": (record.get("source_locations") or {}).get("hi") or {},
            }
        options.append(option)

    section_code = str(record.get("section_code") or "COMPUTER_SCIENCE").upper()
    source_number = record.get("source_question_number")
    source_locations = record.get("source_locations") if isinstance(record.get("source_locations"), dict) else {}
    location = {
        language: value
        for language, value in source_locations.items()
        if language in {"en", "hi"} and isinstance(value, dict)
    }
    snapshot: dict[str, Any] = {
        "question_type": "MCQ",
        "prompt": prompt,
        "prompt_i18n": prompts,
        "options": options,
        "answer_payload": {"kind": "UNRESOLVED", "value": None},
        "explanation": "",
        "explanation_review_status": "PENDING_HUMAN_REVIEW",
        "marks": 1,
        "section_code": section_code,
        "section_name_i18n": {
            "en": {
                "GENERAL_STUDIES": "General Studies",
                "COMPUTER_SCIENCE": "Computer Science",
                "LANGUAGE_QUALIFYING": "Qualifying Language",
            }.get(section_code, section_code.replace("_", " ").title()),
            "hi": {
                "GENERAL_STUDIES": "सामान्य अध्ययन",
                "COMPUTER_SCIENCE": "कंप्यूटर विज्ञान",
                "LANGUAGE_QUALIFYING": "अर्हक भाषा",
            }.get(section_code, section_code.replace("_", " ").title()),
        },
        "section_result_policy": SECTION_POLICY.get(section_code, "SCORED"),
        "topic_tags": record.get("topic_tags") or [],
        "source_question_number": source_number,
        "source_locations": location,
        "source_file_path": pdf_path,
        "source_file_sha256": pdf_sha256,
        "source_exam_cycle": cycle,
        "question_review_status": "PENDING_HUMAN_REVIEW",
        "answer_review_status": "PENDING_HUMAN_REVIEW",
        "native_language_only": bool(record.get("native_language_only", False)),
        "content_language_policy": record.get("content_language_policy", "BILINGUAL_SOURCE_VARIANTS"),
        "review_flags": record.get("review_flags") or [],
        "source_notes": "Source wording extracted from the supplied booklet; explanation requires concise content review.",
        "source_correction": record.get("source_correction"),
    }

    if explanation_proposal is not None:
        explanation_text = explanation_proposal["explanation"]
        snapshot["explanation_i18n"] = {
            "en": norm_text(explanation_text["en"]),
            "hi": norm_text(explanation_text["hi"]),
        }
        snapshot["explanation"] = snapshot["explanation_i18n"]["en"]
        snapshot["explanation_solution_mode"] = explanation_proposal["solution_mode"]
        snapshot["explanation_review_status"] = "PENDING_HUMAN_REVIEW"
        snapshot["explanation_provenance"] = {
            "registry_schema": "quantaedge.bpsc-pyq-explanations.v1",
            "status": "PROPOSED_PENDING_HUMAN_REVIEW",
            "source_pdf_sha256": explanation_proposal["source_pdf_sha256"],
            "source_pages": explanation_proposal["source_pages"],
            "final_key_answer": explanation_proposal["final_key_answer"],
            "source_question_number": explanation_proposal["source_question_number"],
        }

    if answer_key is not None:
        key_value = str(answer_key.get("answer") or "").strip().upper()
        key_provenance = {
            "cycle": answer_key.get("cycle"),
            "booklet_series": answer_key.get("booklet_series"),
            "document_title": answer_key.get("document_title"),
            "document_status": answer_key.get("document_status"),
            "source_url": answer_key.get("source_url"),
            "adopted_as_final": answer_key.get("adopted_as_final") is True,
            "source_question_number": answer_key.get("question_number"),
            "publisher_note": answer_key.get("note", ""),
        }
        if key_provenance["adopted_as_final"] is not True:
            raise ImportErrorSafe(f"{cycle} question {source_number} key is not adopted as final.")
        snapshot["answer_key_provenance"] = key_provenance
        snapshot["answer_key_value"] = key_value
        snapshot["answer_key_status"] = "FINAL" if key_value != "DELETED" else "DELETED"
        if key_value in {"A", "B", "C", "D", "E"}:
            if key_value not in option_keys:
                raise ImportErrorSafe(
                    f"{cycle} question {source_number} final key is option {key_value}, "
                    f"but that option does not exist in the extracted booklet; refusing to remap."
                )
            for option in options:
                option["is_correct"] = str(option.get("key") or "").upper() == key_value
            snapshot["answer_payload"] = {"kind": "OPTION", "value": key_value}
            snapshot["answer_review_status"] = "APPROVED"
            snapshot["source_notes"] = (
                f"Answer {key_value} imported from the adopted final BPSC answer-key document. "
                "A concise explanation must still be written from the source question and all options."
            )
            flags = list(snapshot.get("review_flags") or [])
            flags.extend(["FINAL_ANSWER_KEY_IMPORTED", "EXPLANATION_REQUIRED"])
            snapshot["review_flags"] = list(dict.fromkeys(flags))
        elif key_value == "DELETED":
            snapshot["answer_payload"] = {"kind": "UNRESOLVED", "value": None}
            snapshot["answer_review_status"] = "PENDING_HUMAN_REVIEW"
            snapshot["score_treatment"] = "DELETED_QUESTION_POLICY_REVIEW_REQUIRED"
            snapshot["explanation"] = (
                "The final BPSC answer key marks this question as deleted; no answer option is assigned."
            )
            snapshot["explanation_i18n"] = {
                "en": "The final BPSC answer key marks this question as deleted; no answer option is assigned.",
                "hi": "BPSC की अंतिम उत्तर-कुंजी में यह प्रश्न हटाया गया है; कोई उत्तर-विकल्प निर्धारित नहीं है।",
            }
            flags = list(snapshot.get("review_flags") or [])
            flags.extend(["QUESTION_DELETED_IN_FINAL_KEY", "DELETED_QUESTION_POLICY_REVIEW_REQUIRED"])
            snapshot["review_flags"] = list(dict.fromkeys(flags))
        else:
            raise ImportErrorSafe(f"{cycle} question {source_number} has unsupported final key {key_value!r}.")
        snapshot["explanation_review_status"] = "PENDING_HUMAN_REVIEW"

    stimulus = record.get("stimulus_i18n")
    if isinstance(stimulus, dict):
        filtered = {str(k): norm_text(v) for k, v in stimulus.items() if k in {"en", "hi"} and norm_text(v)}
        if filtered:
            snapshot["stimulus_i18n"] = filtered
            snapshot["stimulus"] = filtered.get("en") or filtered.get("hi") or ""
            snapshot["stimulus_id"] = record.get("stimulus_id")
            snapshot["stimulus_source_languages"] = record.get("stimulus_source_languages") or {}
            snapshot["stimulus_content_kind"] = record.get("stimulus_content_kind", "PROSE")
            snapshot["stimulus_code_line_indices"] = record.get("stimulus_code_line_indices") or []
            snapshot["stimulus_math_line_indices"] = record.get("stimulus_math_line_indices") or []
    if record.get("hindi_stimulus_reconstruction"):
        snapshot["hindi_stimulus_reconstruction"] = record["hindi_stimulus_reconstruction"]
    if record.get("question_set_id"):
        snapshot["question_set_id"] = record["question_set_id"]
        snapshot["question_set_type"] = record.get("question_set_type", "PASSAGE")
    for field in ("prompt_content_kind", "code_line_indices", "math_line_indices", "source_code_preservation_notes"):
        if field in record:
            snapshot[field] = record[field]
    if record.get("native_source_language"):
        snapshot["native_source_language"] = record["native_source_language"]
    if hi and hi.get("prompt_ocr_text"):
        # Preserve the exact encoded source stem beside the reconstructed Unicode prompt.
        # This metadata is intentionally not an approval status; the human-review gates stay pending.
        snapshot["hindi_prompt_reconstruction"] = {
            "method": "TESSERACT_HINDI_OCR",
            "status": "REQUIRES_HUMAN_REVIEW",
            "raw_legacy_text": norm_text(hi.get("prompt_raw")),
            "source_location": location.get("hi") or {},
        }
    return snapshot


def build_paper_plan(cycle: str, record: dict[str, Any], register: dict[str, Any]) -> dict[str, Any]:
    questions = record.get("questions")
    expected = expected_question_count(cycle)
    if not isinstance(questions, list) or len(questions) != expected:
        actual = len(questions) if isinstance(questions, list) else 0
        raise ImportErrorSafe(
            f"{cycle} must have exactly {expected} unique source questions; extraction returned {actual}. No DB rows were written."
        )
    validate_question_inventory(cycle, questions)
    source_meta = next((item for item in register.get("sources", []) if item.get("cycle") == cycle), None)
    if not isinstance(source_meta, dict):
        raise ImportErrorSafe(f"Source register is missing {cycle}.")
    if source_meta.get("source_status") != "VERIFIED_SOURCE_FILE":
        raise ImportErrorSafe(f"{cycle} source is not registered as a verified source file.")
    if source_meta.get("repository_distribution_rights") != "CLEARED_FOR_PUBLIC_REPOSITORY":
        raise ImportErrorSafe(f"{cycle} source is not cleared for repository distribution.")
    pdf_path = str(source_meta.get("binary_path") or "").strip()
    if not pdf_path:
        raise ImportErrorSafe(f"{cycle} source register is missing the repository PDF path.")
    root = REPO_ROOT.resolve()
    source_pdf = (REPO_ROOT / pdf_path).resolve()
    if root not in source_pdf.parents or not source_pdf.is_file():
        raise ImportErrorSafe(f"{cycle} source PDF is missing or outside the repository: {pdf_path}.")
    source_hash = str(source_meta.get("sha256") or "").lower()
    if not re.fullmatch(r"[0-9a-f]{64}", source_hash):
        raise ImportErrorSafe(f"{cycle} has no verified SHA-256 in the source register.")
    if hashlib.sha256(source_pdf.read_bytes()).hexdigest() != source_hash:
        raise ImportErrorSafe(f"{cycle} repository PDF SHA-256 differs from source-register.json.")
    if record.get("source_file", {}).get("sha256", "").lower() != source_hash:
        raise ImportErrorSafe(f"{cycle} source PDF SHA-256 differs from source-register.json.")
    url = source_pdf_url(register, cycle)
    booklet_series = str(source_meta.get("booklet_series") or "").strip().upper()
    if booklet_series != EXPECTED_ANSWER_KEY_SERIES[cycle]:
        raise ImportErrorSafe(
            f"{cycle} source register booklet_series={booklet_series!r} does not match "
            f"the adopted final answer-key series {EXPECTED_ANSWER_KEY_SERIES[cycle]!r}."
        )
    answer_key_registry = load_answer_key_registry()
    answer_key_registry_sha256 = hashlib.sha256(DEFAULT_ANSWER_KEYS.read_bytes()).hexdigest()
    _, source_corrections_sha256 = load_source_corrections(DEFAULT_SOURCE_CORRECTIONS)
    explanation_registry, explanation_registry_sha256 = load_explanation_registry(DEFAULT_EXPLANATIONS)
    key_paper = next(item for item in answer_key_registry["cycles"] if item["cycle"] == cycle)
    snapshots = []
    for question in questions:
        key_entry = final_answer_key_for(
            answer_key_registry, cycle, question.get("source_question_number"), booklet_series
        )
        proposal = explanation_for(
            explanation_registry, cycle, question.get("source_question_number"), source_hash, key_entry
        )
        snapshots.append(build_question_snapshot(
            question, cycle, pdf_path, source_hash, key_entry, proposal
        ))
    answered_count = sum(snapshot.get("answer_key_status") == "FINAL" for snapshot in snapshots)
    deleted_count = sum(snapshot.get("answer_key_status") == "DELETED" for snapshot in snapshots)
    explanation_pending_count = sum(
        snapshot.get("explanation_review_status") == "PENDING_HUMAN_REVIEW" for snapshot in snapshots
    )
    explanation_proposed_count = sum("explanation_provenance" in snapshot for snapshot in snapshots)
    package_body = {
        "schema": "quantaedge.tre-db-import.v1",
        "package_id": PACKAGE_IDS[cycle],
        "package_version": PACKAGE_VERSION,
        "title": record.get("title", f"BPSC {cycle} — Computer Science Previous-Year Paper"),
        "cycle": cycle,
        "source_url": url,
        "source_file_path": pdf_path,
        "source_file_sha256": source_hash,
        "answer_key_registry_sha256": answer_key_registry_sha256,
        "source_corrections_sha256": source_corrections_sha256,
        "explanation_registry_sha256": explanation_registry_sha256,
        "answer_key_document_title": key_paper["answer_key_document_title"],
        "answer_key_source_url": key_paper["answer_key_source_url"],
        "booklet_series": booklet_series,
        "configuration": {
            "duration_minutes": int(record.get("exam_configuration", {}).get("duration_minutes") or 120),
            "marks_per_question": float(record.get("exam_configuration", {}).get("marks_per_question") or 1),
            "negative_marking_fraction": float(record.get("exam_configuration", {}).get("negative_marking_fraction") or 0),
            "scored_sections": record.get("exam_configuration", {}).get("scored_sections", {}),
            "section_counts": record.get("extraction_summary", {}).get("section_counts", {}),
        },
        "question_count": len(snapshots),
        "questions": snapshots,
    }
    return {
        "cycle": cycle,
        "package_id": PACKAGE_IDS[cycle],
        "package_version": PACKAGE_VERSION,
        "title": f"BPSC {cycle} — Computer Science Previous-Year Practice Test",
        "duration_minutes": int(record.get("exam_configuration", {}).get("duration_minutes") or 120),
        "negative_marking_fraction": float(record.get("exam_configuration", {}).get("negative_marking_fraction") or 0),
        "source_url": url,
        "source_file_path": pdf_path,
        "source_file_sha256": source_hash,
        "answer_key_registry_sha256": answer_key_registry_sha256,
        "source_corrections_sha256": source_corrections_sha256,
        "explanation_registry_sha256": explanation_registry_sha256,
        "answer_key_document_title": key_paper["answer_key_document_title"],
        "answer_key_source_url": key_paper["answer_key_source_url"],
        "booklet_series": booklet_series,
        "answer_key_imported_count": answered_count,
        "deleted_question_count": deleted_count,
        "explanation_pending_count": explanation_pending_count,
        "explanation_proposed_count": explanation_proposed_count,
        "package_sha256": sha256_json(package_body),
        "question_snapshots": snapshots,
        "section_counts": record.get("extraction_summary", {}).get("section_counts", {}),
    }


def load_inventory(args: argparse.Namespace) -> tuple[dict[str, Any], dict[str, Any]]:
    if args.inventory:
        inventory_path = args.inventory.resolve()
        if not inventory_path.is_file():
            raise ImportErrorSafe(f"Inventory file not found: {inventory_path}")
        inventory = json.loads(inventory_path.read_text(encoding="utf-8"))
    else:
        archive = args.archive.resolve()
        if not archive.is_file():
            raise ImportErrorSafe(f"TRE source archive not found: {archive}")
        extractor = REPO_ROOT / "scripts" / "extract_tre_source_questions.py"
        if not extractor.is_file():
            raise ImportErrorSafe(f"Existing extraction script not found: {extractor}")
        with tempfile.TemporaryDirectory(prefix="qe-tre4-import-") as work:
            workdir = Path(work)
            output_dir = workdir / "extraction"
            command = [
                sys.executable, str(extractor),
                "--archive", str(archive),
                "--output-dir", str(output_dir),
                "--repo-root", str(workdir),
            ]
            proc = subprocess.run(command, cwd=REPO_ROOT, text=True, capture_output=True, check=False)
            if proc.returncode != 0:
                raise ImportErrorSafe(
                    "TRE source extraction failed. No DB changes were made.\n"
                    + (proc.stdout[-6000:] if proc.stdout else "")
                    + (proc.stderr[-6000:] if proc.stderr else "")
                )
            inventory_path = output_dir / "tre-question-inventory.json"
            inventory = json.loads(inventory_path.read_text(encoding="utf-8"))
    if inventory.get("schema") != "quantaedge.tre-question-source-inventory.v1":
        raise ImportErrorSafe("Unsupported TRE inventory schema.")
    try:
        inventory = apply_source_question_corrections(inventory, DEFAULT_SOURCE_CORRECTIONS)
    except (ValueError, OSError) as exc:
        raise ImportErrorSafe(f"Source question correction validation failed: {exc}") from exc
    register_path = args.register.resolve()
    if not register_path.is_file():
        raise ImportErrorSafe(f"Source register not found: {register_path}")
    register = json.loads(register_path.read_text(encoding="utf-8"))
    if register.get("schema") != "quantaedge.assessment-source-register.v1":
        raise ImportErrorSafe("Unsupported TRE source-register schema.")
    return inventory, register


def database_url(args: argparse.Namespace) -> str:
    value = args.database_url or os.getenv("TRE4_DATABASE_URL") or os.getenv("SPRING_DATASOURCE_URL")
    if not value:
        raise ImportErrorSafe(
            "Set TRE4_DATABASE_URL or SPRING_DATASOURCE_URL, or pass --database-url. "
            "The default run is dry-run and does not need a DB URL."
        )
    value = value.strip()
    if value.startswith("jdbc:postgresql://"):
        value = value[len("jdbc:"):]
    if not value.startswith(("postgresql://", "postgres://")):
        raise ImportErrorSafe("Database URL must be a PostgreSQL URL (or jdbc:postgresql:// URL).")
    return value


def require_loopback_database_url(value: str) -> None:
    """Keep the repair-only path from ever targeting a production or remote database."""
    parsed = urlparse(str(value or "").strip())
    if parsed.scheme not in {"postgres", "postgresql"} or parsed.hostname not in {"localhost", "127.0.0.1", "::1"}:
        raise ImportErrorSafe(
            "The --repair-draft-hindi operation is restricted to localhost/loopback PostgreSQL. "
            "Refusing to change a remote or production database."
        )


def ensure_schema(cursor: Any) -> None:
    cursor.execute("""
        SELECT to_regclass('public.course_type_registry'),
               to_regclass('public.curriculum_program_delivery_mode'),
               to_regclass('public.institution_course_identity'),
               to_regclass('public.course_assessment_pack'),
               to_regclass('public.course_assessment_pack_item'),
               to_regprocedure('public.assign_assessment_public_id()'),
               to_regprocedure('public.course_content_fingerprint(bigint)'),
               to_regprocedure('public.assessment_only_course_ready(bigint)'),
               to_regprocedure('public.tre4_source_package_ready(bigint)'),
               to_regprocedure('public.assessment_only_course_publish_ready(bigint)'),
               to_regprocedure('public.course_marketplace_content_type_ready(bigint)'),
               to_regprocedure('public.assessment_question_snapshot_publish_ready(jsonb)'),
               pg_get_functiondef(to_regprocedure('public.assign_assessment_public_id()')),
               pg_get_functiondef(to_regprocedure('public.course_content_fingerprint(bigint)')),
               pg_get_functiondef(to_regprocedure('public.assessment_only_course_ready(bigint)')),
               pg_get_functiondef(to_regprocedure('public.tre4_source_package_ready(bigint)')),
               pg_get_functiondef(to_regprocedure('public.assessment_only_course_publish_ready(bigint)')),
               pg_get_functiondef(to_regprocedure('public.course_marketplace_content_type_ready(bigint)')),
               pg_get_functiondef(to_regprocedure('public.assessment_question_snapshot_publish_ready(jsonb)'))
    """)
    row = cursor.fetchone()
    if not row or any(value is None for value in row):
        raise ImportErrorSafe(
            "Required migrations V168, V177, V180, V198, V199, V200, V202, and V204 are missing. "
            "Start the API against this database and verify Flyway completes before importing."
        )
    assessment_id_definition = str(row[12] or "")
    fingerprint_definition = str(row[13] or "")
    generic_readiness_definition = str(row[14] or "")
    tre4_readiness_definition = str(row[15] or "")
    publish_readiness_definition = str(row[16] or "")
    course_type_readiness_definition = str(row[17] or "")
    answer_gate_definition = str(row[18] or "")

    # V198 is essential: classless ASSESSMENT tests still need their registered course-scoped IDs.
    if "A subjectless assessment requires an assessment-only or competitive course" not in assessment_id_definition:
        raise ImportErrorSafe(
            "Flyway V198 is required so subjectless tests receive course-scoped public IDs only for ASSESSMENT/COMPETITIVE courses."
        )

    cursor.execute("SELECT status FROM public.course_type_registry WHERE code='ASSESSMENT'")
    type_row = cursor.fetchone()
    if not type_row or type_row[0] != "ACTIVE":
        raise ImportErrorSafe("The HRMS ASSESSMENT course type must be ACTIVE before TRE papers can be imported.")

    if "assessment-pack-item" not in fingerprint_definition:
        raise ImportErrorSafe(
            "Flyway V196 is required so course release fingerprints include test packs and pack items."
        )
    if "course_assessment_pack_item" not in generic_readiness_definition:
        raise ImportErrorSafe(
            "Flyway V199 is required: generic ASSESSMENT release readiness must validate the test-pack hierarchy."
        )
    if "TRE 3.0" in generic_readiness_definition:
        raise ImportErrorSafe(
            "Generic ASSESSMENT readiness must not hard-code TRE-specific question counts; apply the corrected Flyway V199."
        )
    if "course_assessment_pack_item" not in tre4_readiness_definition:
        raise ImportErrorSafe(
            "Flyway V199 is required: TRE source-package readiness must validate test packs, not school chapters."
        )
    if "assessment_question_snapshot_publish_ready(aq.question_snapshot)" not in generic_readiness_definition:
        raise ImportErrorSafe(
            "Flyway V204 is required: generic assessment readiness must use the typed question/answer review gate."
        )
    if "assessment_question_snapshot_publish_ready(aq.question_snapshot)" not in tre4_readiness_definition:
        raise ImportErrorSafe(
            "Flyway V204 is required: TRE readiness must use the same typed question/answer review gate."
        )
    if "course_marketplace_content_type_ready" not in course_type_readiness_definition or "assessment_only_course_publish_ready" not in course_type_readiness_definition:
        raise ImportErrorSafe(
            "Flyway V202 is required: course-type-aware Marketplace readiness must be available for release submission."
        )
    if "registered_type.status='ACTIVE'" not in course_type_readiness_definition or "identity.status='ACTIVE'" not in course_type_readiness_definition:
        raise ImportErrorSafe(
            "Flyway V205 is required: Marketplace readiness must require an active registered type and active source-owned course identity."
        )
    if "conflicting_release.source_institution_id<>identity.source_institution_id" not in course_type_readiness_definition:
        raise ImportErrorSafe(
            "Flyway V205 is required: Marketplace readiness must reject courses whose release ownership conflicts with the source institution identity."
        )
    if "p.course_type_code='ASSESSMENT'" not in course_type_readiness_definition or "p.course_type_code='K12'" not in course_type_readiness_definition:
        raise ImportErrorSafe(
            "Flyway V205 is required: Marketplace readiness must use the registered course type, not infer the hierarchy from legacy tables."
        )
    if "assessment_question_snapshot_publish_ready" not in answer_gate_definition:
        raise ImportErrorSafe("Flyway V204 is required: the shared typed assessment question/answer review function is unavailable.")
    if (
        "BILINGUAL_SOURCE_VARIANTS" not in answer_gate_definition
        or "explanation_i18n" not in answer_gate_definition
        or "TRE 1.0" not in answer_gate_definition
        or "TRE 3.0" not in answer_gate_definition
    ):
        raise ImportErrorSafe(
            "Flyway V220 is required: the shared TRE question publication gate must require both "
            "English and Hindi explanations for bilingual source questions."
        )
    if "assessment_only_course_publish_ready" not in publish_readiness_definition:
        raise ImportErrorSafe("Flyway V200 is required: generic assessment Marketplace publication readiness is unavailable.")
    if not re.search(
        r"'TRE 3\.0'::varchar,\s*'tre4-bpsc-tre-3-0-computer-science'::varchar,\s*150",
        tre4_readiness_definition,
    ):
        raise ImportErrorSafe(
            "Flyway V199 is required: the TRE-specific readiness contract must expect all 150 source questions."
        )


def get_or_create_course(cursor: Any, institution_id: int) -> tuple[int, str, bool]:
    """Create/reuse this course only when its stable source identity exists before its graph."""
    internal_code = f"I{institution_id}_{COURSE_CODE_SUFFIX}"
    cursor.execute("""
        SELECT id,display_name,status,public_id,class_id,course_type_code,course_identity_id
        FROM curriculum_program
        WHERE code=%s AND curriculum_version=%s
        FOR UPDATE
    """, (internal_code, COURSE_VERSION))
    rows = cursor.fetchall()
    if len(rows) > 1:
        raise ImportErrorSafe("Multiple TRE-4 course rows exist for the same institution-scoped key; refusing to choose one.")
    if rows:
        course_id, display_name, status, public_id, class_id, course_type, identity_id = rows[0]
        if display_name != COURSE_TITLE or status != "ACTIVE" or not public_id:
            raise ImportErrorSafe("Existing TRE-4 course metadata differs from the expected source course.")
        if class_id is not None:
            raise ImportErrorSafe(
                "Existing TRE-4 course still has a curriculum-class link. This importer now requires the registered "
                "ASSESSMENT hierarchy and will not rewrite a K12-shaped course in place. Reconcile that draft through "
                "the course-version workflow before retrying."
            )
        if course_type != COURSE_TYPE_CODE:
            raise ImportErrorSafe("Existing TRE-4 course is not registered as course_type_code='ASSESSMENT'.")
        if identity_id is None:
            raise ImportErrorSafe(
                "The existing TRE-4 graph has no stable course identity and is treated as obsolete. "
                "Do not attach an identity to historical content in place; create a fresh source-owned course through HRMS."
            )
        return int(course_id), str(public_id), False

    stable_key = COURSE_CODE_SUFFIX
    cursor.execute("""
        SELECT id,display_name,course_type_code,status
        FROM institution_course_identity
        WHERE source_institution_id=%s AND stable_course_key=%s
        FOR UPDATE
    """, (institution_id, stable_key))
    identities = cursor.fetchall()
    if len(identities) > 1:
        raise ImportErrorSafe("Multiple stable TRE-4 identities exist for this institution; refusing to choose one.")
    if identities:
        identity_id, identity_name, identity_type, identity_status = identities[0]
        if identity_name != COURSE_TITLE or identity_type != COURSE_TYPE_CODE or identity_status != "ACTIVE":
            raise ImportErrorSafe("The stable TRE-4 identity exists with conflicting metadata.")
        cursor.execute("""
            SELECT count(*) FROM curriculum_program
            WHERE course_identity_id=%s
        """, (identity_id,))
        linked_versions = int(cursor.fetchone()[0])
        if linked_versions:
            raise ImportErrorSafe(
                "The TRE-4 identity already has a course graph. Use the current HRMS course-version workflow; "
                "the importer will not create a second v1 graph for an existing identity."
            )
    else:
        cursor.execute("""
            INSERT INTO institution_course_identity(
              source_institution_id,stable_course_key,display_name,course_type_code,course_expiry_policy_required
            ) VALUES (%s,%s,%s,'ASSESSMENT',true) RETURNING id
        """, (institution_id, stable_key, COURSE_TITLE))
        identity_id = int(cursor.fetchone()[0])

    cursor.execute("""
        INSERT INTO curriculum_program(
          class_id,code,display_name,stream_code,curriculum_version,status,notes,public_id_prefix,
          course_type_code,course_identity_id,content_version_no
        ) VALUES (NULL,%s,%s,'BPSC_TRE',%s,'ACTIVE',%s,'INS','ASSESSMENT',%s,1)
        RETURNING id,public_id
    """, (
        internal_code, COURSE_TITLE, COURSE_VERSION,
        "QuantaEdge-origin BPSC TRE Computer Science Previous-Year Practice Series. Hierarchy is course → test packs → assessments → ordered question snapshots; source questions and answers remain review-gated.",
        identity_id,
    ))
    course_id, public_id = cursor.fetchone()
    return int(course_id), str(public_id), True


def ensure_course_identity(cursor: Any, institution_id: int, course_id: int) -> int:
    """Validate the identity already attached at graph creation; never repair an orphan in place."""
    cursor.execute("""
        SELECT p.display_name,p.course_type_code,p.course_identity_id,
               i.source_institution_id,i.stable_course_key,i.course_type_code,i.status
        FROM curriculum_program p
        LEFT JOIN institution_course_identity i ON i.id=p.course_identity_id
        WHERE p.id=%s FOR UPDATE OF p
    """, (course_id,))
    row = cursor.fetchone()
    if not row or row[0] != COURSE_TITLE:
        raise ImportErrorSafe("TRE-4 course identity cannot be reconciled with the expected source course.")
    display_name, course_type, identity_id, owner_id, saved_key, identity_type, identity_status = row
    if identity_id is None:
        raise ImportErrorSafe(
            "An unlinked TRE-4 course is an obsolete/orphan graph. The importer will not rewrite it in place; "
            "create a fresh course through the current HRMS/source-owned workflow."
        )
    if int(owner_id or 0) != institution_id or saved_key != COURSE_CODE_SUFFIX:
        raise ImportErrorSafe("TRE-4 course is linked to a different source identity; refusing cross-institution mutation.")
    if identity_status != "ACTIVE":
        raise ImportErrorSafe("TRE-4 course is linked to an inactive identity; reconcile it through HRMS before importing.")
    if course_type != COURSE_TYPE_CODE or identity_type != COURSE_TYPE_CODE:
        raise ImportErrorSafe("TRE-4 course identity has a conflicting type; refusing to retype existing content.")
    return int(identity_id)


def ensure_delivery_mode(cursor: Any, course_id: int) -> None:
    cursor.execute("SELECT delivery_mode FROM curriculum_program_delivery_mode WHERE program_id=%s FOR UPDATE", (course_id,))
    row = cursor.fetchone()
    if row:
        if row[0] != "ASSESSMENT_ONLY":
            raise ImportErrorSafe("TRE-4 course has a conflicting delivery mode; refusing to overwrite it.")
        return
    cursor.execute("""
        INSERT INTO curriculum_program_delivery_mode(program_id,delivery_mode)
        VALUES (%s,'ASSESSMENT_ONLY')
    """, (course_id,))


def ensure_source_assignment(cursor: Any, institution_id: int, release_id: int) -> int:
    cursor.execute("""
        SELECT id,status,assignment_source FROM institution_course_assignment
        WHERE institution_id=%s AND course_release_id=%s FOR UPDATE
    """, (institution_id, release_id))
    row = cursor.fetchone()
    if row:
        if row[1] != "ASSIGNED":
            raise ImportErrorSafe("The QuantaEdge source assignment exists but is not active; refusing to reactivate it silently.")
        return int(row[0])
    cursor.execute("""
        INSERT INTO institution_course_assignment(
          institution_id,course_release_id,status,assignment_source,assigned_at,created_at,updated_at
        ) VALUES (%s,%s,'ASSIGNED','ORIGIN',now(),now(),now()) RETURNING id
    """, (institution_id, release_id))
    return int(cursor.fetchone()[0])


def insert_assessment(cursor: Any, course_id: int, paper: dict[str, Any]) -> tuple[int, bool]:
    """Persist a test as a course-level ASSESSMENT, not under a K12 subject/chapter."""
    package_id = paper["package_id"]
    cursor.execute("""
        SELECT id,title,status,source_package_sha256,
               (SELECT count(*) FROM assessment_question aq WHERE aq.assessment_id=a.id) AS question_count,
               subject_id,chapter_id,assessment_type,portable_assessment_type,source_exam_cycle,source_url
        FROM assessment a
        WHERE a.course_id=%s AND a.source_package_id=%s AND a.source_package_version=%s
        FOR UPDATE
    """, (course_id, package_id, paper["package_version"]))
    existing = cursor.fetchall()
    expected_count = len(paper["question_snapshots"])
    if existing:
        if len(existing) != 1:
            raise ImportErrorSafe(f"Multiple DB assessments exist for {package_id} {paper['package_version']}.")
        (
            assessment_id, title, status, digest, question_count, subject_id, chapter_id,
            assessment_type, portable_type, source_cycle, source_url,
        ) = existing[0]
        if (
            title != paper["title"] or digest is None
            or str(digest).strip().lower() != paper["package_sha256"]
            or int(question_count) != expected_count
            or status not in {"DRAFT", "PUBLISHED"}
            or subject_id is not None or chapter_id is not None
            or assessment_type != "PREVIOUS_YEAR_PAPER"
            or portable_type != "PREVIOUS_YEAR_PAPER"
            or source_cycle != paper["cycle"]
            or source_url != paper["source_url"]
        ):
            raise ImportErrorSafe(
                f"Existing {package_id} differs from source inventory. No updates/deletes were attempted; review it and create a reviewed version explicitly."
            )
        return int(assessment_id), False

    cursor.execute("""
        INSERT INTO assessment(
          course_id,title,description,subject_id,chapter_id,duration_minutes,max_attempts,
          negative_marking_fraction,status,assessment_type,is_generated,source_package_id,
          source_package_version,source_package_sha256,source_exam_cycle,source_url,portable_assessment_type
        ) VALUES (%s,%s,%s,NULL,NULL,%s,3,%s,'DRAFT','PREVIOUS_YEAR_PAPER',false,%s,%s,%s,%s,%s,'PREVIOUS_YEAR_PAPER')
        RETURNING id
    """, (
        course_id, paper["title"],
        f"{paper['cycle']} source-paper practice test. Adopted final-key values are stored with source provenance; explanations and deleted-question scoring treatment remain separate review gates.",
        paper["duration_minutes"], paper["negative_marking_fraction"],
        package_id, paper["package_version"], paper["package_sha256"], paper["cycle"], paper["source_url"],
    ))
    assessment_id = int(cursor.fetchone()[0])
    for sequence, snapshot in enumerate(paper["question_snapshots"], 1):
        cursor.execute("""
            INSERT INTO assessment_question(
              assessment_id,source_question_id,sequence_no,max_marks,question_snapshot
            ) VALUES (%s,NULL,%s,1,%s::jsonb)
        """, (assessment_id, sequence, json.dumps(snapshot, ensure_ascii=False, separators=(",", ":"))))
    cursor.execute("""
        INSERT INTO assessment_audit_log(
          assessment_id,actor_role,action,previous_status,new_status,note,occurred_at
        ) VALUES (%s,'SYSTEM_IMPORT','ASSESSMENT_IMPORTED',NULL,'DRAFT',%s,now())
    """, (assessment_id, (
        f"Imported {expected_count} source questions from {package_id}; "
        f"{paper.get('answer_key_imported_count', 0)} final answers carry key provenance, "
        f"{paper.get('deleted_question_count', 0)} deleted items remain flagged, "
        "explanations remain pending and the test is not published."
    )))
    return assessment_id, True


def ensure_test_pack(
    cursor: Any, institution_id: int, course_id: int, assessment_id: int, paper: dict[str, Any]
) -> tuple[int, bool]:
    """Create one versioned test pack per paper and attach its ordered assessment item."""
    package_id = str(paper["package_id"])
    package_version = str(paper["package_version"])
    pack_title = f"BPSC {paper['cycle']} — Computer Science Previous-Year Paper"
    cursor.execute("""
        SELECT id,source_institution_id,title,status,content_sha256
        FROM course_assessment_pack
        WHERE course_id=%s AND pack_code=%s AND pack_version=%s
        FOR UPDATE
    """, (course_id, package_id, package_version))
    existing = cursor.fetchall()
    if existing:
        if len(existing) != 1:
            raise ImportErrorSafe(f"Multiple test packs exist for {package_id} {package_version}; refusing to choose one.")
        pack_id, source_institution_id, title, status, content_sha256 = existing[0]
        if (
            int(source_institution_id) != institution_id
            or title != pack_title
            or str(content_sha256 or "").strip().lower() != str(paper["package_sha256"]).lower()
            or status not in {"DRAFT", "PUBLISHED"}
        ):
            raise ImportErrorSafe(
                f"Existing test pack {package_id} {package_version} conflicts with the verified source package; "
                "no existing pack was changed."
            )
        cursor.execute("""
            SELECT assessment_id,sequence_no,test_kind
            FROM course_assessment_pack_item
            WHERE pack_id=%s ORDER BY sequence_no,id
        """, (pack_id,))
        items = cursor.fetchall()
        if len(items) != 1 or (
            int(items[0][0]) != assessment_id
            or int(items[0][1]) != 1
            or items[0][2] != "PREVIOUS_YEAR_PAPER"
        ):
            raise ImportErrorSafe(
                f"Existing test pack {package_id} has a missing or conflicting assessment item; no records were changed."
            )
        cursor.execute("""
            SELECT status,source_package_id,source_package_version,source_package_sha256,
                   assessment_type,portable_assessment_type,subject_id,chapter_id,source_exam_cycle,source_url
            FROM assessment
            WHERE id=%s AND course_id=%s
            FOR UPDATE
        """, (assessment_id, course_id))
        linked_test = cursor.fetchone()
        if (
            not linked_test
            or linked_test[1] != package_id
            or linked_test[2] != package_version
            or str(linked_test[3] or "").strip().lower() != str(paper["package_sha256"]).lower()
            or linked_test[4] != "PREVIOUS_YEAR_PAPER"
            or linked_test[5] != "PREVIOUS_YEAR_PAPER"
            or linked_test[6] is not None or linked_test[7] is not None
            or linked_test[8] != paper["cycle"]
            or linked_test[9] != paper["source_url"]
        ):
            raise ImportErrorSafe(
                f"Existing test pack {package_id} is linked to a test whose status or ASSESSMENT metadata differs; no records were changed."
            )
        return int(pack_id), False

    cursor.execute("""
        SELECT status FROM assessment
        WHERE id=%s AND course_id=%s
        FOR UPDATE
    """, (assessment_id, course_id))
    assessment_row = cursor.fetchone()
    if not assessment_row or assessment_row[0] != "DRAFT":
        raise ImportErrorSafe(
            f"Assessment {assessment_id} has no matching test pack and is not an untouched DRAFT; "
            "the importer will not retrofit a reviewed/published assessment."
        )
    cursor.execute("""
        SELECT pack.id
        FROM course_assessment_pack_item item
        JOIN course_assessment_pack pack ON pack.id=item.pack_id
        WHERE item.assessment_id=%s
        FOR UPDATE OF pack
    """, (assessment_id,))
    if cursor.fetchone() is not None:
        raise ImportErrorSafe(
            f"Assessment {assessment_id} is already attached to another test pack; refusing to duplicate it."
        )
    cursor.execute("""
        INSERT INTO course_assessment_pack(
          course_id,source_institution_id,pack_code,pack_version,title,description,
          status,content_sha256,open_book_enabled,resource_policy,created_by_staff_id
        ) VALUES (%s,%s,%s,%s,%s,%s,'DRAFT',%s,false,
                  '{"mode":"CLOSED_BOOK","resources":[]}'::jsonb,NULL)
        RETURNING id
    """, (
        course_id, institution_id, package_id, package_version, pack_title,
        f"Versioned source-paper pack for {paper['cycle']}. The assessment and every answer remain draft until human review.",
        paper["package_sha256"],
    ))
    pack_id = int(cursor.fetchone()[0])
    cursor.execute("""
        INSERT INTO course_assessment_pack_item(pack_id,assessment_id,sequence_no,test_kind)
        VALUES (%s,%s,1,'PREVIOUS_YEAR_PAPER')
    """, (pack_id, assessment_id))
    return pack_id, True


def resolve_quantaedge_source_institution(cursor: Any) -> int:
    """Resolve the existing source tenant by stable code; display_name is editable metadata."""
    cursor.execute("""
        SELECT id,status,display_name FROM public.institution_tenant
        WHERE tenant_code='QUANTA-EDGE'
        FOR UPDATE
    """)
    rows = cursor.fetchall()
    if not rows:
        raise ImportErrorSafe(
            "No institution_tenant row exists for tenant_code='QUANTA-EDGE'. "
            "Verify this is the intended local database and that Flyway V125 "
            "(which seeds the local QuantaEdge tenant) was applied. The importer "
            "will not create or activate an institution implicitly."
        )
    if len(rows) != 1:
        raise ImportErrorSafe(
            f"Expected one source institution for tenant_code='QUANTA-EDGE'; found {len(rows)}. "
            "Resolve the duplicate tenant records before importing."
        )
    institution_id, status, display_name = rows[0]
    if status != "ACTIVE":
        raise ImportErrorSafe(
            f"Source institution QUANTA-EDGE exists (display name {display_name!r}) but its status is "
            f"{status!r}, not 'ACTIVE'. Reactivate it through the authorized HRMS/platform institution "
            "workflow before importing; the importer will not change institution status."
        )
    return int(institution_id)


def lock_latest_draft_release(cursor: Any, institution_id: int, course_id: int) -> tuple[Any, ...] | None:
    """Lock and validate every release guard that protects the course graph from mutation."""
    cursor.execute("""
        SELECT id,release_version,release_state,content_fingerprint
        FROM institution_course_release
        WHERE source_institution_id=%s AND program_id=%s
        ORDER BY release_version DESC,id DESC LIMIT 1 FOR UPDATE
    """, (institution_id, course_id))
    row = cursor.fetchone()
    if row and str(row[2]) != "DRAFT":
        raise ImportErrorSafe(
            f"The latest BPSC TRE Computer Science Previous-Year Practice Series release is {row[2]}; source import only writes into an editable DRAFT release. "
            "Use the supported release/version workflow before importing revised content."
        )

    # The database immutability trigger applies to the course graph if ANY release for this
    # program has entered one of these states, even if a newer DRAFT row exists.
    cursor.execute("""
        SELECT id,release_state
        FROM institution_course_release
        WHERE program_id=%s
          AND release_state IN ('IN_QUALITY_REVIEW','QUALITY_APPROVED','SHAREABLE','LEGACY_MIGRATED','WITHDRAWN')
        ORDER BY release_version DESC,id DESC
        LIMIT 1 FOR UPDATE
    """, (course_id,))
    frozen_release = cursor.fetchone()
    if frozen_release:
        raise ImportErrorSafe(
            f"BPSC TRE Computer Science Previous-Year Practice Series graph is immutable because release {frozen_release[0]} is {frozen_release[1]}. "
            "Create/fork a new course version through the supported course-version workflow; do not import into the frozen graph."
        )

    cursor.execute("""
        SELECT id,status
        FROM institution_marketplace_offer
        WHERE course_id=%s AND (status='PUBLISHED' OR hrms_published_by_staff_id IS NOT NULL)
        ORDER BY updated_at DESC,id DESC
        LIMIT 1 FOR UPDATE
    """, (course_id,))
    published_offer = cursor.fetchone()
    if published_offer:
        raise ImportErrorSafe(
            f"BPSC TRE Computer Science Previous-Year Practice Series graph is immutable because Marketplace offer {published_offer[0]} has reached published state/history. "
            "Create/fork a new course version through the supported course-version workflow before importing changes."
        )
    return row




def database_repair_draft_hindi(args: argparse.Namespace, papers: list[dict[str, Any]]) -> dict[str, Any]:
    """Repair OCR-reconstructed Hindi prompts in the existing, still-editable TRE draft only.

    This deliberately does not create a course, alter answers, set review states, publish content,
    or touch assessments/packs/releases outside DRAFT. All changes participate in one transaction.
    """
    try:
        import psycopg  # type: ignore[import-not-found]
    except ImportError as exc:
        raise ImportErrorSafe(
            "psycopg 3 is required for --repair-draft-hindi. Install it with: "
            "python -m pip install 'psycopg[binary]>=3.2,<4'"
        ) from exc

    url = database_url(args)
    require_loopback_database_url(url)
    report: dict[str, Any] = {
        "mode": "REPAIR_DRAFT_HINDI",
        "course": COURSE_TITLE,
        "sourceInstitution": "QUANTA-EDGE",
        "studentDeliveryAllowed": False,
        "published": False,
        "papers": [],
    }
    with psycopg.connect(url) as connection:
        with connection.cursor() as cursor:
            ensure_schema(cursor)
            institution_id = resolve_quantaedge_source_institution(cursor)
            internal_code = f"I{institution_id}_{COURSE_CODE_SUFFIX}"
            cursor.execute("""
                SELECT id,display_name,status,public_id,class_id,course_type_code,course_identity_id
                FROM curriculum_program
                WHERE code=%s AND curriculum_version=%s
                FOR UPDATE
            """, (internal_code, COURSE_VERSION))
            course_rows = cursor.fetchall()
            if len(course_rows) != 1:
                raise ImportErrorSafe(
                    "Draft repair requires exactly one already-existing TRE Previous-Year Practice Series course. "
                    "It will not create or choose a course implicitly."
                )
            course_id, display_name, status, public_id, class_id, course_type, identity_id = course_rows[0]
            if (
                display_name != COURSE_TITLE or status != "ACTIVE" or not public_id
                or class_id is not None or course_type != COURSE_TYPE_CODE or identity_id is None
            ):
                raise ImportErrorSafe(
                    "The existing TRE course identity/type differs from the expected ASSESSMENT draft. "
                    "No records were changed."
                )
            ensure_course_identity(cursor, institution_id, int(course_id))
            release_row = lock_latest_draft_release(cursor, institution_id, int(course_id))
            if not release_row:
                raise ImportErrorSafe("No existing DRAFT TRE course release was found; refusing to repair an untracked graph.")
            release_id, release_version, release_state, _saved_fingerprint = release_row
            if str(release_state) != "DRAFT":
                raise ImportErrorSafe("Hindi draft repair is permitted only while the latest course release is DRAFT.")

            prepared: list[dict[str, Any]] = []
            total_candidates = 0
            total_unreconstructed = 0
            for paper in papers:
                cycle = str(paper["cycle"])
                cursor.execute("""
                    SELECT id,title,status,source_package_id,source_package_version,source_package_sha256,
                           source_exam_cycle,source_url,assessment_type,portable_assessment_type
                    FROM assessment
                    WHERE course_id=%s AND source_package_id=%s AND source_package_version=%s
                    FOR UPDATE
                """, (course_id, paper["package_id"], paper["package_version"]))
                assessment_rows = cursor.fetchall()
                if len(assessment_rows) != 1:
                    raise ImportErrorSafe(
                        f"{cycle} requires exactly one existing assessment for {paper['package_id']} "
                        f"{paper['package_version']}; found {len(assessment_rows)}. No records were changed."
                    )
                assessment = assessment_rows[0]
                (
                    assessment_id, title, assessment_status, saved_package_id, saved_package_version,
                    _saved_package_sha, source_cycle, source_url, assessment_type, portable_type,
                ) = assessment
                if (
                    title != paper["title"] or assessment_status != "DRAFT"
                    or saved_package_id != paper["package_id"]
                    or str(saved_package_version) != str(paper["package_version"])
                    or source_cycle != cycle or source_url != paper["source_url"]
                    or assessment_type != "PREVIOUS_YEAR_PAPER" or portable_type != "PREVIOUS_YEAR_PAPER"
                ):
                    raise ImportErrorSafe(
                        f"{cycle} assessment is not the expected editable DRAFT source paper. "
                        "Reviewed/published or mismatched content is never rewritten."
                    )

                cursor.execute("""
                    SELECT id,status,title,content_sha256
                    FROM course_assessment_pack
                    WHERE course_id=%s AND pack_code=%s AND pack_version=%s
                    FOR UPDATE
                """, (course_id, paper["package_id"], paper["package_version"]))
                pack_rows = cursor.fetchall()
                if len(pack_rows) != 1:
                    raise ImportErrorSafe(
                        f"{cycle} requires exactly one existing source test pack; found {len(pack_rows)}."
                    )
                pack_id, pack_status, pack_title, _saved_pack_sha = pack_rows[0]
                if (
                    pack_status != "DRAFT"
                    or pack_title != f"BPSC {cycle} — Computer Science Previous-Year Paper"
                ):
                    raise ImportErrorSafe(
                        f"{cycle} test pack is not the expected DRAFT pack. No published pack can be repaired."
                    )

                cursor.execute("""
                    SELECT id,sequence_no,question_snapshot
                    FROM assessment_question WHERE assessment_id=%s
                    ORDER BY sequence_no,id FOR UPDATE
                """, (assessment_id,))
                question_rows = cursor.fetchall()
                incoming_questions = paper["question_snapshots"]
                if len(question_rows) != len(incoming_questions):
                    raise ImportErrorSafe(
                        f"{cycle} question count differs from the source inventory "
                        f"({len(question_rows)} database rows vs {len(incoming_questions)} source rows)."
                    )

                updates: list[tuple[int, dict[str, Any]]] = []
                candidate_count = 0
                skipped_count = 0
                reconstructed_prompt_count = 0
                reconstructed_option_count = 0
                reconstructed_stimulus_count = 0
                for row, incoming in zip(question_rows, incoming_questions):
                    question_id, sequence_no, current = row
                    if not isinstance(current, dict):
                        raise ImportErrorSafe(f"{cycle} question {sequence_no} has an unreadable snapshot.")
                    if int(sequence_no) < 1 or int(sequence_no) > len(incoming_questions):
                        raise ImportErrorSafe(f"{cycle} has an invalid question sequence; refusing positional repair.")
                    if str(current.get("source_question_number")) != str(incoming.get("source_question_number")):
                        raise ImportErrorSafe(
                            f"{cycle} sequence {sequence_no} does not match source question "
                            f"{incoming.get('source_question_number')}; no content was changed."
                        )
                    if (
                        str(current.get("question_review_status", "PENDING_HUMAN_REVIEW")).upper() != "PENDING_HUMAN_REVIEW"
                        or str(current.get("answer_review_status", "PENDING_HUMAN_REVIEW")).upper() != "PENDING_HUMAN_REVIEW"
                    ):
                        raise ImportErrorSafe(
                            f"{cycle} sequence {sequence_no} has already been approved/rejected in at least one review gate. "
                            "The draft repair requires all questions and answers to remain pending."
                        )

                    source_number = str(current.get("source_question_number"))
                    current_location = (current.get("source_locations") or {}).get("hi") or {}
                    incoming_location = (incoming.get("source_locations") or {}).get("hi") or {}
                    if (
                        str(current.get("source_exam_cycle") or "") != cycle
                        or str(current.get("source_file_sha256") or "").lower() != str(paper["source_file_sha256"]).lower()
                        or (current_location and incoming_location and current_location != incoming_location)
                    ):
                        raise ImportErrorSafe(
                            f"{cycle} question {source_number} has different source provenance from the requested PDF. "
                            "No existing content was changed."
                        )

                    reconstruction = incoming.get("hindi_prompt_reconstruction")
                    incoming_prompts = incoming.get("prompt_i18n")
                    target_hindi = incoming_prompts.get("hi") if isinstance(incoming_prompts, dict) else None
                    has_prompt_ocr = bool(
                        isinstance(reconstruction, dict)
                        and reconstruction.get("method") == "TESSERACT_HINDI_OCR"
                        and reconstruction.get("status") == "REQUIRES_HUMAN_REVIEW"
                        and isinstance(target_hindi, str)
                        and target_hindi.strip()
                    )
                    changed = False
                    has_option_ocr = False
                    has_stimulus_ocr = False
                    if has_prompt_ocr:
                        candidate_count += 1
                        prompts = current.get("prompt_i18n")
                        if not isinstance(prompts, dict):
                            prompts = {}
                            current["prompt_i18n"] = prompts
                        old_hindi = str(prompts.get("hi") or "")
                        old_metadata = current.get("hindi_prompt_reconstruction")
                        if old_hindi != target_hindi or old_metadata != reconstruction:
                            prompts["hi"] = target_hindi
                            # For native-Hindi-only qualifying questions, top-level prompt mirrors hi.
                            if not str(prompts.get("en") or "").strip():
                                current["prompt"] = target_hindi
                            current["hindi_prompt_reconstruction"] = reconstruction
                            changed = True
                            reconstructed_prompt_count += 1
                    if has_prompt_ocr:
                        for field in (
                            "prompt_content_kind", "code_line_indices", "math_line_indices",
                            "source_code_preservation_notes",
                        ):
                            if field in incoming and current.get(field) != incoming[field]:
                                current[field] = incoming[field]
                                changed = True

                    incoming_options = incoming.get("options")
                    current_options = current.get("options")
                    if not isinstance(incoming_options, list) or not isinstance(current_options, list):
                        raise ImportErrorSafe(
                            f"{cycle} question {source_number} has an unreadable option list; no content was changed."
                        )
                    current_options_by_key: dict[str, dict[str, Any]] = {}
                    for current_option in current_options:
                        if not isinstance(current_option, dict):
                            raise ImportErrorSafe(f"{cycle} question {source_number} has an invalid option record.")
                        option_key = str(current_option.get("option_key") or current_option.get("key") or "").strip().upper()
                        if not option_key or option_key in current_options_by_key:
                            raise ImportErrorSafe(f"{cycle} question {source_number} has duplicate or missing option identities.")
                        current_options_by_key[option_key] = current_option

                    for incoming_option in incoming_options:
                        if not isinstance(incoming_option, dict):
                            raise ImportErrorSafe(f"{cycle} question {source_number} has an invalid source option record.")
                        option_reconstruction = incoming_option.get("hindi_ocr_reconstruction")
                        if not (
                            isinstance(option_reconstruction, dict)
                            and option_reconstruction.get("method") == "TESSERACT_HINDI_OCR"
                            and option_reconstruction.get("status") == "REQUIRES_HUMAN_REVIEW"
                        ):
                            continue
                        option_key = str(incoming_option.get("option_key") or incoming_option.get("key") or "").strip().upper()
                        current_option = current_options_by_key.get(option_key)
                        if current_option is None:
                            raise ImportErrorSafe(
                                f"{cycle} question {source_number} OCR option {option_key} is absent from the existing snapshot."
                            )
                        incoming_i18n = incoming_option.get("text_i18n")
                        target_option_hindi = incoming_i18n.get("hi") if isinstance(incoming_i18n, dict) else None
                        if not isinstance(target_option_hindi, str) or not target_option_hindi.strip():
                            raise ImportErrorSafe(
                                f"{cycle} question {source_number} OCR option {option_key} has no Unicode Hindi text."
                            )
                        candidate_count += 1
                        has_option_ocr = True
                        option_i18n = current_option.get("text_i18n")
                        if not isinstance(option_i18n, dict):
                            option_i18n = {}
                            current_option["text_i18n"] = option_i18n
                        if (
                            str(option_i18n.get("hi") or "") != target_option_hindi
                            or current_option.get("hindi_ocr_reconstruction") != option_reconstruction
                        ):
                            option_i18n["hi"] = target_option_hindi
                            current_option["hindi_ocr_reconstruction"] = option_reconstruction
                            changed = True
                            reconstructed_option_count += 1
                        for field in ("label", "content_kind", "code_line_indices", "math_line_indices", "source_code_preservation_notes"):
                            if field in incoming_option and current_option.get(field) != incoming_option[field]:
                                current_option[field] = incoming_option[field]
                                changed = True

                    stimulus_reconstruction = incoming.get("hindi_stimulus_reconstruction")
                    incoming_stimulus = incoming.get("stimulus_i18n")
                    target_stimulus_hindi = incoming_stimulus.get("hi") if isinstance(incoming_stimulus, dict) else None
                    if (
                        isinstance(stimulus_reconstruction, dict)
                        and stimulus_reconstruction.get("method") == "TESSERACT_HINDI_OCR"
                        and stimulus_reconstruction.get("status") == "REQUIRES_HUMAN_REVIEW"
                        and isinstance(target_stimulus_hindi, str)
                        and len(re.findall(r"[\u0900-\u097F]", target_stimulus_hindi)) >= 20
                    ):
                        candidate_count += 1
                        has_stimulus_ocr = True
                        current_stimulus = current.get("stimulus_i18n")
                        if not isinstance(current_stimulus, dict):
                            current_stimulus = {}
                            current["stimulus_i18n"] = current_stimulus
                        if (
                            str(current_stimulus.get("hi") or "") != target_stimulus_hindi
                            or current.get("hindi_stimulus_reconstruction") != stimulus_reconstruction
                        ):
                            current_stimulus["hi"] = target_stimulus_hindi
                            if not str(current_stimulus.get("en") or "").strip():
                                current["stimulus"] = target_stimulus_hindi
                            current["hindi_stimulus_reconstruction"] = stimulus_reconstruction
                            changed = True
                            reconstructed_stimulus_count += 1
                        for field in (
                            "stimulus_content_kind", "stimulus_code_line_indices", "stimulus_math_line_indices",
                        ):
                            if field in incoming and current.get(field) != incoming[field]:
                                current[field] = incoming[field]
                                changed = True
                    if has_prompt_ocr or has_option_ocr or has_stimulus_ocr:
                        incoming_flags = incoming.get("review_flags")
                        current_flags = current.get("review_flags")
                        if isinstance(incoming_flags, list):
                            existing_flags = current_flags if isinstance(current_flags, list) else []
                            # Preserve any draft-specific/manual flags while adding the source audit flags.
                            merged_flags = list(dict.fromkeys(
                                [str(flag) for flag in existing_flags]
                                + [str(flag) for flag in incoming_flags]
                            ))
                            if merged_flags != current_flags:
                                current["review_flags"] = merged_flags
                                changed = True
                    if not (has_prompt_ocr or has_option_ocr or has_stimulus_ocr):
                        skipped_count += 1
                    if changed:
                        updates.append((int(question_id), current))

                prepared.append({
                    "cycle": cycle,
                    "assessment_id": int(assessment_id),
                    "pack_id": int(pack_id),
                    "package_sha256": paper["package_sha256"],
                    "question_updates": updates,
                    "reconstructed_count": len(updates),
                    "reconstructed_prompt_count": reconstructed_prompt_count,
                    "reconstructed_option_count": reconstructed_option_count,
                    "reconstructed_stimulus_count": reconstructed_stimulus_count,
                    "candidate_count": candidate_count,
                    "unreconstructed_count": skipped_count,
                    "question_count": len(question_rows),
                })
                total_candidates += candidate_count
                total_unreconstructed += skipped_count

            if total_candidates == 0:
                raise ImportErrorSafe(
                    "The current inventory contains no successful SHREE-DEV Hindi prompt or option OCR reconstructions. "
                    "Install Tesseract with Hindi trained data and regenerate the inventory before applying repair."
                )

            for item in prepared:
                for question_id, snapshot in item["question_updates"]:
                    cursor.execute("""
                        UPDATE assessment_question
                        SET question_snapshot=%s::jsonb
                        WHERE id=%s AND assessment_id=%s
                    """, (
                        json.dumps(snapshot, ensure_ascii=False, separators=(",", ":")),
                        question_id, item["assessment_id"],
                    ))
                    if cursor.rowcount != 1:
                        raise ImportErrorSafe(
                            f"{item['cycle']} question {question_id} changed concurrently; the repair transaction was rolled back."
                        )
                # The source hash must describe the repaired draft snapshot, so a later dry-run/apply
                # recognizes this exact source package rather than treating it as an unrelated edit.
                cursor.execute("""
                    UPDATE assessment
                    SET source_package_sha256=%s
                    WHERE id=%s AND course_id=%s AND status='DRAFT'
                """, (item["package_sha256"], item["assessment_id"], course_id))
                if cursor.rowcount != 1:
                    raise ImportErrorSafe(f"{item['cycle']} assessment changed concurrently; repair rolled back.")
                cursor.execute("""
                    UPDATE course_assessment_pack
                    SET content_sha256=%s,updated_at=now()
                    WHERE id=%s AND course_id=%s AND status='DRAFT'
                """, (item["package_sha256"], item["pack_id"], course_id))
                if cursor.rowcount != 1:
                    raise ImportErrorSafe(f"{item['cycle']} test pack changed concurrently; repair rolled back.")
                if item["reconstructed_count"]:
                    cursor.execute("""
                        INSERT INTO assessment_audit_log(
                          assessment_id,actor_role,action,previous_status,new_status,note,occurred_at
                        ) VALUES (%s,'SYSTEM_IMPORT','TRE_HINDI_PROMPTS_RECONSTRUCTED','DRAFT','DRAFT',%s,now())
                    """, (
                        item["assessment_id"],
                        f"Reconstructed {item['reconstructed_prompt_count']} Hindi prompt(s) and "
                        f"{item['reconstructed_option_count']} Hindi option(s), and "
                        f"{item['reconstructed_stimulus_count']} shared Hindi passage(s) from the original PDF via OCR. "
                        "All question/answer review states remain pending; human verification is required.",
                    ))
                report["papers"].append({
                    "cycle": item["cycle"],
                    "assessmentId": item["assessment_id"],
                    "testPackId": item["pack_id"],
                    "questionCount": item["question_count"],
                    "ocrCandidates": item["candidate_count"],
                    "questionsUpdated": item["reconstructed_count"],
                    "reconstructedPromptsUpdated": item["reconstructed_prompt_count"],
                    "reconstructedOptionsUpdated": item["reconstructed_option_count"],
                    "reconstructedStimuliUpdated": item["reconstructed_stimulus_count"],
                    "questionsWithoutConfidentOcr": item["unreconstructed_count"],
                    "assessmentStatus": "DRAFT",
                    "testPackStatus": "DRAFT",
                })

            cursor.execute("SELECT course_content_fingerprint(%s)", (course_id,))
            fingerprint = str(cursor.fetchone()[0]).strip()
            cursor.execute("""
                UPDATE institution_course_release
                SET content_fingerprint=%s,updated_at=now()
                WHERE id=%s AND source_institution_id=%s AND release_state='DRAFT'
            """, (fingerprint, release_id, institution_id))
            if cursor.rowcount != 1:
                raise ImportErrorSafe("The TRE course release changed concurrently; repair transaction rolled back.")
            report.update({
                "applied": True,
                "courseId": int(course_id),
                "releaseId": int(release_id),
                "releaseVersion": int(release_version),
                "releaseState": "DRAFT",
                "releaseFingerprint": fingerprint,
                "ocrCandidates": total_candidates,
                "questionsWithoutConfidentOcr": total_unreconstructed,
                "answersModified": False,
                "reviewStatesChanged": False,
                "publicationChanged": False,
                "nextStep": (
                    "Visually compare reconstructed Hindi against the linked PDF source page. "
                    "The corrected text remains pending review; enter/verify authoritative answers and explanations "
                    "through the existing Admin question-review workspace before publication."
                ),
            })
    return report


def database_import(args: argparse.Namespace, papers: list[dict[str, Any]], archive_sha256: str) -> dict[str, Any]:
    try:
        import psycopg  # type: ignore[import-not-found]
    except ImportError as exc:
        raise ImportErrorSafe(
            "psycopg 3 is required for --apply. Install it with: python -m pip install 'psycopg[binary]>=3.2,<4'"
        ) from exc
    url = database_url(args)
    summary: dict[str, Any] = {
        "course": COURSE_TITLE,
        "courseTypeCode": COURSE_TYPE_CODE,
        "deliveryMode": "ASSESSMENT_ONLY",
        "hierarchy": "COURSE → TEST PACK → ASSESSMENT → ORDERED QUESTIONS",
        "papers": [],
        "submittedForReview": False,
    }
    with psycopg.connect(url) as connection:
        with connection.cursor() as cursor:
            ensure_schema(cursor)
            institution_id = resolve_quantaedge_source_institution(cursor)
            course_id, public_id, created_course = get_or_create_course(cursor, institution_id)
            course_identity_id = ensure_course_identity(cursor, institution_id, course_id)
            ensure_delivery_mode(cursor, course_id)
            # Lock and validate the release before touching assessments, question snapshots or packs.
            # Import never publishes tests/packs or approves anything. The explicit submit flag can
            # only request DRAFT -> IN_QUALITY_REVIEW after both database readiness gates pass.
            release_row = lock_latest_draft_release(cursor, institution_id, course_id)

            created_assessments: list[int] = []
            created_test_packs: list[int] = []
            for paper in papers:
                assessment_id, created = insert_assessment(cursor, course_id, paper)
                pack_id, pack_created = ensure_test_pack(cursor, institution_id, course_id, assessment_id, paper)
                if created:
                    created_assessments.append(assessment_id)
                if pack_created:
                    created_test_packs.append(pack_id)
                cursor.execute("SELECT status FROM assessment WHERE id=%s AND course_id=%s FOR UPDATE", (assessment_id, course_id))
                assessment_state_row = cursor.fetchone()
                cursor.execute("SELECT status FROM course_assessment_pack WHERE id=%s AND course_id=%s FOR UPDATE", (pack_id, course_id))
                pack_state_row = cursor.fetchone()
                if not assessment_state_row or not pack_state_row:
                    raise ImportErrorSafe(f"{paper['cycle']} assessment/test-pack lifecycle rows disappeared during import.")
                assessment_state = str(assessment_state_row[0])
                pack_state = str(pack_state_row[0])
                cursor.execute("""
                    SELECT coalesce(question_snapshot->>'question_review_status','PENDING_HUMAN_REVIEW') AS status,
                           count(*)
                    FROM assessment_question WHERE assessment_id=%s GROUP BY 1
                """, (assessment_id,))
                question_review_states = {str(row[0]): int(row[1]) for row in cursor.fetchall()}
                cursor.execute("""
                    SELECT coalesce(question_snapshot->>'answer_review_status','PENDING_HUMAN_REVIEW') AS status,
                           count(*)
                    FROM assessment_question WHERE assessment_id=%s GROUP BY 1
                """, (assessment_id,))
                answer_review_states = {str(row[0]): int(row[1]) for row in cursor.fetchall()}
                summary["papers"].append({
                    "cycle": paper["cycle"],
                    "assessmentId": assessment_id,
                    "assessmentStatus": assessment_state,
                    "testPackId": pack_id,
                    "testPackStatus": pack_state,
                    "testPackCode": paper["package_id"],
                    "testPackVersion": paper["package_version"],
                    "questionCount": len(paper["question_snapshots"]),
                    "questionReviewStatusCounts": question_review_states,
                    "answerReviewStatusCounts": answer_review_states,
                    "status": assessment_state,
                    "testPackCreated": pack_created,
                    "inserted": created,
                    "packageSha256": paper["package_sha256"],
                })

            cursor.execute("SELECT course_content_fingerprint(%s)", (course_id,))
            fingerprint = str(cursor.fetchone()[0]).strip()

            # Structural package integrity is mandatory even for a DRAFT-only import.
            cursor.execute("SELECT tre4_source_package_ready(%s)", (course_id,))
            tre_ready_row = cursor.fetchone()
            if not tre_ready_row or tre_ready_row[0] is not True:
                raise ImportErrorSafe(
                    "TRE source-package readiness failed after import. The transaction will roll back; "
                    "no incomplete pack graph will be kept."
                )

            requested_submit_for_review = bool(args.submit_for_review)
            submission_deferred = False
            submit_for_review = False
            publish_ready = False
            if requested_submit_for_review:
                cursor.execute("SELECT assessment_only_course_publish_ready(%s)", (course_id,))
                publish_ready_row = cursor.fetchone()
                assessment_publish_ready = bool(publish_ready_row and publish_ready_row[0] is True)
                cursor.execute("SELECT course_marketplace_content_type_ready(%s)", (course_id,))
                course_type_ready_row = cursor.fetchone()
                course_type_ready = bool(course_type_ready_row and course_type_ready_row[0] is True)
                publish_ready = assessment_publish_ready and course_type_ready
                if not publish_ready:
                    submission_deferred = True
                    summary["submissionDeferred"] = True
                    summary["submissionDeferralReason"] = (
                        "Release submission was not performed: at least one assessment/test pack is "
                        "not published, a question/answer review gate is incomplete, or the registered "
                        "course type/source identity/delivery mode fails Marketplace readiness. The release remains "
                        "DRAFT. Complete human question/answer review, correct any course registration mismatch, and publish each assessment through "
                        "the supported Admin Web workflow, then rerun with --submit-for-review."
                    )
                elif release_row is None:
                    # Persist the first DRAFT release before a later invocation can submit it.
                    # Never create a release directly in IN_QUALITY_REVIEW in its first transaction.
                    submission_deferred = True
                    summary["submissionDeferred"] = True
                    summary["submissionDeferralReason"] = (
                        "All content passes the current publish-readiness gate, but this run is creating "
                        "the first course release. It has been persisted as DRAFT first; rerun this script "
                        "with --apply --submit-for-review to advance that existing DRAFT release into "
                        "IN_QUALITY_REVIEW."
                    )
                else:
                    # Match the same active-type, institution-identity and release-ownership gate
                    # used by source release submission, HRMS assignment and Marketplace.
                    cursor.execute("SELECT course_marketplace_content_type_ready(%s)", (course_id,))
                    type_ready_row = cursor.fetchone()
                    if type_ready_row and type_ready_row[0] is True:
                        # Assessments/packs reached PUBLISHED only through the normal, audited API.
                        submit_for_review = True
                    else:
                        submission_deferred = True
                        summary["submissionDeferred"] = True
                        summary["submissionDeferralReason"] = (
                            "Release submission was not performed because the canonical course-type/ownership readiness "
                            "gate failed. Verify the course type is ACTIVE, the institution-owned identity matches it, "
                            "and every release belongs to the source institution. No lifecycle state was advanced."
                        )

            release_created = False
            release_submitted = False
            if release_row is None:
                cursor.execute("""
                    INSERT INTO institution_course_release(
                      source_institution_id,program_id,release_version,release_state,content_fingerprint,
                      submitted_at,submitted_by_institution_admin_id,submitted_by_staff_id,
                      legacy_migration,legacy_migration_note,created_at,updated_at
                    ) VALUES (%s,%s,1,'DRAFT',%s,NULL,NULL,NULL,false,NULL,now(),now())
                    RETURNING id,release_version,release_state,content_fingerprint
                """, (institution_id, course_id, fingerprint))
                release_row = cursor.fetchone()
                release_created = True
            else:
                release_id, release_version, release_state, saved_fingerprint = release_row
                if str(release_state) != "DRAFT":
                    raise ImportErrorSafe(f"Release {release_id} is {release_state}; only DRAFT releases may be imported.")
                if submit_for_review:
                    cursor.execute("""
                        UPDATE institution_course_release
                        SET release_state='IN_QUALITY_REVIEW',content_fingerprint=%s,
                            submitted_at=now(),submitted_by_institution_admin_id=NULL,
                            submitted_by_staff_id=NULL,updated_at=now()
                        WHERE id=%s AND source_institution_id=%s AND release_state='DRAFT'
                    """, (fingerprint, release_id, institution_id))
                    if cursor.rowcount != 1:
                        raise ImportErrorSafe("The editable BPSC TRE Computer Science Previous-Year Practice Series release changed concurrently; retry the import.")
                    release_submitted = True
                elif str(saved_fingerprint or "").strip() != fingerprint:
                    cursor.execute("""
                        UPDATE institution_course_release
                        SET content_fingerprint=%s,updated_at=now()
                        WHERE id=%s AND source_institution_id=%s AND release_state='DRAFT'
                    """, (fingerprint, release_id, institution_id))
                    if cursor.rowcount != 1:
                        raise ImportErrorSafe("The editable TRE-4 release changed concurrently; retry the import.")
                cursor.execute("""
                    SELECT id,release_version,release_state,content_fingerprint
                    FROM institution_course_release WHERE id=%s
                """, (release_id,))
                release_row = cursor.fetchone()
            if not release_row:
                raise ImportErrorSafe("BPSC TRE Computer Science Previous-Year Practice Series release row is missing after import.")
            release_id, release_version, release_state, _ = release_row
            if str(release_state) not in ({"DRAFT", "IN_QUALITY_REVIEW"} if release_submitted else {"DRAFT"}):
                raise ImportErrorSafe("BPSC TRE Computer Science Previous-Year Practice Series import ended in an unexpected lifecycle state.")
            assignment_id = ensure_source_assignment(cursor, institution_id, int(release_id))
            if created_course:
                cursor.execute("""
                    INSERT INTO institution_course_lifecycle_event(
                      institution_id,course_release_id,assignment_id,event_type,details
                    ) VALUES (%s,%s,%s,'COURSE_CREATED',%s::jsonb)
                """, (institution_id, release_id, assignment_id, json.dumps({
                    "courseId": course_id, "courseCode": f"I{institution_id}_{COURSE_CODE_SUFFIX}",
                    "courseIdentityId": course_identity_id, "publicId": public_id,
                    "courseTypeCode": COURSE_TYPE_CODE,
                    "hierarchy": "COURSE_TEST_PACK_ASSESSMENT_ORDERED_QUESTIONS",
                    "testPackIds": [row["testPackId"] for row in summary["papers"]],
                    "deliveryMode": "ASSESSMENT_ONLY", "source": "scripts/import_tre4_course.py",
                })))
            if release_submitted:
                cursor.execute("""
                    INSERT INTO institution_course_lifecycle_event(
                      institution_id,course_release_id,assignment_id,event_type,details
                    ) VALUES (%s,%s,%s,'RELEASE_SUBMITTED',%s::jsonb)
                """, (institution_id, release_id, assignment_id, json.dumps({
                    "courseId": course_id,
                    "workflow": "BPSC TRE Computer Science Previous-Year Practice Series import CLI",
                    "deliveryMode": "ASSESSMENT_ONLY",
                    "sourceArchiveSha256": archive_sha256,
                    "reviewRequired": True,
                    "studentDeliveryAllowed": False,
                    "submissionGate": "assessment_only_course_publish_ready+course_marketplace_content_type_ready",
                })))

            summary.update({
                "applied": True,
                "institutionId": institution_id,
                "courseId": course_id,
                "coursePublicId": public_id,
                "courseTypeCode": COURSE_TYPE_CODE,
                "hierarchy": "COURSE → TEST PACK → ASSESSMENT → ORDERED QUESTIONS",
                "testPackCount": len(summary["papers"]),
                "createdTestPacks": created_test_packs,
                "releaseId": int(release_id),
                "releaseVersion": int(release_version),
                "releaseState": str(release_state),
                "assignmentId": assignment_id,
                "createdCourse": created_course,
                "createdAssessments": created_assessments,
                "releaseFingerprint": fingerprint,
                "studentDeliveryAllowed": False,
                "submittedForReview": str(release_state) == "IN_QUALITY_REVIEW",
                "submissionDeferred": submission_deferred,
                "submissionDeferralReason": summary.get("submissionDeferralReason", ""),
                "nextStep": (
                    "1) Human-review every source question and authoritative answer; 2) publish each assessment through the supported, audited assessment API; "
                    "3) verify each complete pack is PUBLISHED; 4) rerun this script with --apply --submit-for-review to advance the ready DRAFT release to IN_QUALITY_REVIEW; "
                    "5) HRMS performs quality review and moves it to QUALITY_APPROVED; 6) the source-institution approver moves it to SHAREABLE; "
                    "7) HRMS creates/configures the Marketplace offer and advances it through DRAFT → IN_REVIEW → APPROVED → PUBLISHED. "
                    "The script does not invent reviewer approval, publish assessments, perform HRMS decisions, or publish Marketplace offers."
                ),
            })
    return summary


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--archive", type=Path, default=DEFAULT_ARCHIVE, help="Source archive ZIP (default: data/TRE-4_PYQ.zip).")
    parser.add_argument("--register", type=Path, default=DEFAULT_REGISTER, help="Verified source-register.json.")
    parser.add_argument("--inventory", type=Path, help="Use a previously generated tre-question-inventory.json instead of extracting.")
    parser.add_argument("--database-url", help="PostgreSQL URL; otherwise TRE4_DATABASE_URL or SPRING_DATASOURCE_URL is used.")
    parser.add_argument("--apply", action="store_true", help="Commit the classless ASSESSMENT course, versioned test packs, draft tests, questions, and release records. Without this flag, no DB writes occur.")
    parser.add_argument(
        "--repair-draft-hindi", action="store_true",
        help="With --apply, repair only OCR-reconstructed Hindi prompts in the already-existing TRE course while its release, assessments, and packs are DRAFT and every question/answer review state is still pending.",
    )
    parser.add_argument(
        "--submit-for-review", action="store_true",
        help="With --apply, transition the source release DRAFT → IN_QUALITY_REVIEW only when all assessments and complete test packs are already PUBLISHED and every server-side review/readiness gate passes. Does not approve or publish content."
    )
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    if args.submit_for_review and not args.apply:
        print("ERROR: --submit-for-review requires --apply.", file=sys.stderr)
        return 2
    if args.repair_draft_hindi and not args.apply:
        print("ERROR: --repair-draft-hindi requires --apply; without it no database repair is attempted.", file=sys.stderr)
        return 2
    if args.repair_draft_hindi and args.submit_for_review:
        print("ERROR: --repair-draft-hindi cannot be combined with --submit-for-review. Repair and review submission are separate lifecycle actions.", file=sys.stderr)
        return 2
    try:
        inventory, register = load_inventory(args)
        papers_map = inventory.get("papers")
        if not isinstance(papers_map, dict):
            raise ImportErrorSafe("Inventory has no papers object.")
        papers = [build_paper_plan(cycle, papers_map.get(cycle) or {}, register) for cycle in EXPECTED_QUESTIONS]
        if args.apply:
            validate_tre_hindi_ocr_preflight(papers)
        archive_hash = str(inventory.get("source_archive", {}).get("sha256") or "")
        if not re.fullmatch(r"[0-9a-fA-F]{64}", archive_hash):
            raise ImportErrorSafe("Inventory has no valid source archive SHA-256.")
        plan = {
            "mode": "REPAIR_DRAFT_HINDI" if args.repair_draft_hindi else "APPLY" if args.apply else "DRY_RUN",
            "course": COURSE_TITLE,
            "sourceInstitution": "QUANTA-EDGE",
            "courseTypeCode": COURSE_TYPE_CODE,
            "deliveryMode": "ASSESSMENT_ONLY",
            "hierarchy": "COURSE → TEST PACK → ASSESSMENT → ORDERED QUESTIONS",
            "testPackCount": len(papers),
            "sourceArchiveSha256": archive_hash,
            "papers": [
                {
                    "cycle": paper["cycle"],
                    "packageId": paper["package_id"],
                    "testPackCode": paper["package_id"],
                    "testPackVersion": paper["package_version"],
                    "questionCount": len(paper["question_snapshots"]),
                    "durationMinutes": paper["duration_minutes"],
                    "negativeMarkingFraction": paper["negative_marking_fraction"],
                    "sourceFileSha256": paper["source_file_sha256"],
                    "explanationProposedCount": paper["explanation_proposed_count"],
                    "explanationPendingCount": paper["explanation_pending_count"],
                    "packageSha256": paper["package_sha256"],
                    "draftOnly": True,
                    "answersReviewed": False,
                }
                for paper in papers
            ],
            "studentDeliveryAllowed": False,
            "submitForReviewRequested": bool(args.submit_for_review),
            "submissionWillRequirePublishedAssessmentsAndPacks": True,
        }
        if not args.apply:
            print(json.dumps(plan, ensure_ascii=False, indent=2))
            return 0
        report = (
            database_repair_draft_hindi(args, papers)
            if args.repair_draft_hindi
            else database_import(args, papers, archive_hash)
        )
        print(json.dumps(report, ensure_ascii=False, indent=2))
        return 0
    except (ImportErrorSafe, OSError, ValueError, json.JSONDecodeError, subprocess.SubprocessError) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
