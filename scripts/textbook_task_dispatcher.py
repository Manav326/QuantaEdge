#!/usr/bin/env python3
"""Validate, start and dispatch one explicitly selected QuantaEdge textbook task."""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any

# Direct execution sets sys.path[0] to scripts/, not the repository root.
REPO_ROOT = Path(__file__).resolve().parents[1]
if str(REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(REPO_ROOT))

from scripts.plan_textbook_layer45_matrix import BOOK_PAIRS
from scripts.plan_textbook_layers_6_8_matrix import plan_sources
from scripts.textbook_operations_control import change_state
from scripts.textbook_full_pipeline_continuation import dispatch_workflow

TASKS = {
    "refresh_source_cache",
    "repair_source_cache_queue",
    "extract_and_mirror",
    "prepare_layers_1_5",
    "repair_layers_4_5",
    "rebuild_corrections",
    "layers_6_8",
    "progress_report",
}
CACHE_WORKFLOW = "textbook-cache.yml"
EXTRACTION_WORKFLOW = "textbook-extraction-pilot.yml"
LAYER45_WORKFLOW = "textbook-visual-candidates-v3.yml"
LAYERS68_WORKFLOW = "textbook-layers-6-8-matrix.yml"
PROGRESS_WORKFLOW = "textbook-progress-report.yml"


def _require_acknowledgement(task: str, confirmed: bool) -> None:
    if task != "progress_report" and not confirmed:
        raise ValueError("confirm_expensive_processing=true is required before dispatching a textbook task.")


def build_task_plan(values: dict[str, Any]) -> dict[str, Any]:
    task = str(values.get("task") or "").strip()
    if task not in TASKS:
        raise ValueError(f"Unsupported textbook task: {task!r}")
    if task == "progress_report":
        return {"task": task, "workflow": PROGRESS_WORKFLOW, "inputs": {}, "stage": None, "classes": [6, 7, 8]}

    _require_acknowledgement(task, bool(values.get("confirm_expensive_processing")))
    class_scope = str(values.get("class_no") or "all").strip()
    if class_scope not in {"all", "6", "7", "8"}:
        raise ValueError("class_no must be all, 6, 7 or 8.")
    pair_id = str(values.get("book_pair_id") or "all").strip()
    known_pairs = {item["book_pair_id"]: item for item in BOOK_PAIRS}
    if pair_id != "all":
        pair = known_pairs.get(pair_id)
        if pair is None:
            raise ValueError(f"Unknown bilingual book_pair_id: {pair_id!r}")
        if class_scope != "all" and pair["class_no"] != class_scope:
            raise ValueError(f"book_pair_id {pair_id!r} is not in Class {class_scope}.")

    max_parallel = int(values.get("max_parallel", 2))
    if max_parallel not in {1, 2, 4, 8}:
        raise ValueError("max_parallel must be 1, 2, 4 or 8.")
    selected_classes = [6, 7, 8] if class_scope == "all" else [int(class_scope)]
    vision_model = str(values.get("vision_model") or "qwen2.5vl:3b").strip()
    generation_model = str(values.get("generation_model") or "qwen3.5:4b").strip()
    max_model_calls = int(values.get("max_model_calls", 6))
    if not 1 <= max_model_calls <= 20:
        raise ValueError("max_model_calls must be in 1..20.")
    checkpoint_every = str(values.get("checkpoint_every") or "2")
    if checkpoint_every not in {"1", "2", "3", "5"}:
        raise ValueError("checkpoint_every must be 1, 2, 3 or 5.")
    checkpoint_batch_size = str(values.get("checkpoint_batch_size") or "10")
    if checkpoint_batch_size not in {"5", "10"}:
        raise ValueError("checkpoint_batch_size must be 5 or 10.")

    if task in {"refresh_source_cache", "repair_source_cache_queue"}:
        cache_class = int(values.get("cache_class_no", 6))
        if cache_class not in {6, 7, 8}:
            raise ValueError("cache_class_no must be one of Classes 6, 7 or 8.")
        if class_scope != "all" and int(class_scope) != cache_class:
            raise ValueError(f"cache_class_no={cache_class} does not match selected class scope {class_scope}.")
        language = str(values.get("cache_language") or "both")
        if language not in {"both", "hindi", "english"}:
            raise ValueError("cache_language must be both, hindi or english.")
        inputs = {
            "language": language,
            "class_no": cache_class,
            "download_artifacts": bool(values.get("cache_download_artifacts", False)),
            "book_code": str(values.get("cache_book_code") or ""),
            "max_books": int(values.get("cache_max_books", 0)),
            "refresh": task == "refresh_source_cache" or bool(values.get("cache_refresh")),
            "download_workers": int(values.get("cache_download_workers", 2)),
            "push_batch_size": int(values.get("cache_push_batch_size", 2)),
            "retry_rounds": int(values.get("cache_retry_rounds", 3)),
            "repair_queue": task == "repair_source_cache_queue",
        }
        if inputs["download_workers"] not in range(1, 9) or inputs["push_batch_size"] not in range(1, 9):
            raise ValueError("Cache download_workers and push_batch_size must be 1–8.")
        if inputs["max_books"] < 0 or inputs["retry_rounds"] not in range(1, 6):
            raise ValueError("Cache max_books must be non-negative and retry_rounds must be 1–5.")
        return {
            "task": task, "workflow": CACHE_WORKFLOW, "inputs": inputs,
            "stage": "cache", "classes": [cache_class],
            "state_task": task,
        }

    if task == "extract_and_mirror":
        return {
            "task": task, "workflow": EXTRACTION_WORKFLOW,
            "inputs": {"class_no": class_scope},
            "stage": "extraction", "classes": selected_classes,
            "state_task": task,
        }

    if task == "prepare_layers_1_5":
        mode = str(values.get("analysis_mode") or "prepare_only")
        if mode not in {"prepare_only", "analyze_all", "resume_preparation"}:
            raise ValueError("prepare analysis_mode must be prepare_only, analyze_all or resume_preparation.")
        if mode == "analyze_all" and (class_scope != "all" or pair_id != "all"):
            raise ValueError("Coordinated analyze_all is class-wide. Use class_no=all and book_pair_id=all.")
        inputs = {
            "operation": "process", "class_no": class_scope, "book_pair_id": pair_id,
            "analysis_mode": mode, "vision_model": vision_model,
            "checkpoint_batch_size": checkpoint_batch_size, "max_parallel": str(max_parallel),
        }
        return {
            "task": task, "workflow": LAYER45_WORKFLOW, "inputs": inputs,
            "stage": "layers_1_5", "classes": [6, 7, 8],
            "state_task": f"{task}:{mode}",
        }

    if task == "repair_layers_4_5":
        if class_scope != "all" or pair_id != "all":
            raise ValueError("Layer 4–5 resume coordinator is class-wide. Use class_no=all and book_pair_id=all.")
        inputs = {
            "operation": "process", "class_no": "all", "book_pair_id": "all",
            "analysis_mode": "resume_layers_4_5", "vision_model": vision_model,
            "checkpoint_batch_size": checkpoint_batch_size, "max_parallel": str(max_parallel),
        }
        return {
            "task": task, "workflow": LAYER45_WORKFLOW, "inputs": inputs,
            "stage": "layers_1_5", "classes": [6, 7, 8],
            "state_task": task,
        }

    if task == "rebuild_corrections":
        inputs = {"operation": "rebuild_corrections", "class_no": class_scope, "book_pair_id": pair_id}
        return {
            "task": task, "workflow": LAYER45_WORKFLOW, "inputs": inputs,
            "stage": "layers_1_5", "classes": [6, 7, 8],
            "state_task": task,
        }

    if task == "layers_6_8":
        if not bool(values.get("allow_experimental_model")):
            raise ValueError("allow_experimental_model=true is required for experimental Layers 6–8 draft generation.")
        mode = str(values.get("generation_mode") or "run")
        if mode not in {"run", "resume"}:
            raise ValueError("generation_mode must be run or resume.")
        source_book_id = str(values.get("source_book_id") or "all")
        selected = plan_sources(class_scope, source_book_id)
        if source_book_id != "all" and len(selected) != 1:
            raise ValueError("An exact source_book_id must resolve to exactly one whole-book edition.")
        inputs = {
            "mode": mode, "class_no": class_scope, "source_book_id": source_book_id,
            "generation_model": generation_model, "max_model_calls": max_model_calls,
            "checkpoint_every": checkpoint_every, "max_parallel": str(max_parallel),
            "allow_experimental_model": True,
        }
        source_scope_classes = sorted({int(row["class_no"]) for row in selected})
        return {
            "task": task, "workflow": LAYERS68_WORKFLOW, "inputs": inputs,
            "stage": "layers_6_8", "classes": source_scope_classes,
            "state_task": task,
        }

    raise ValueError(f"No dispatch implementation exists for task {task!r}.")


def start_and_dispatch(repo: Path, repository: str, token: str, values: dict[str, Any],
                       *, dispatch=None) -> dict[str, Any]:
    dispatch = dispatch or dispatch_workflow
    plan = build_task_plan(values)
    if plan["stage"] is None:
        dispatch(repository, plan["workflow"], plan["inputs"], token)
        return {"action": "DISPATCHED_READ_ONLY_REPORT", "workflow": plan["workflow"]}

    reason = (
        f"Manual textbook task {plan['task']}; "
        f"class_scope={values.get('class_no') or 'all'}; "
        f"book_pair_id={values.get('book_pair_id') or 'all'}; "
        f"source_book_id={values.get('source_book_id') or 'all'}"
    )
    state = change_state(
        repo.resolve(), "start", stage=plan["stage"], classes=plan["classes"],
        max_parallel=int(
            plan["inputs"].get("download_workers", values.get("max_parallel", 2))
            if plan["stage"] == "cache" else values.get("max_parallel", 2)
        ), reason=reason,
        allow_experimental_model=bool(values.get("allow_experimental_model")),
        generation_model=str(values.get("generation_model") or "qwen3.5:4b"),
        vision_model=str(values.get("vision_model") or "qwen2.5vl:3b"),
        max_model_calls=int(values.get("max_model_calls", 6)),
        checkpoint_every=int(values.get("checkpoint_every", 2)),
        checkpoint_batch_size=str(values.get("checkpoint_batch_size") or "10"),
        task=str(plan.get("state_task") or plan["task"]),
        source_book_id=str(values.get("source_book_id") or "all"),
    )
    try:
        dispatch(repository, plan["workflow"], plan["inputs"], token)
    except Exception as exc:
        try:
            change_state(repo.resolve(), "fail", reason=f"Task dispatch failed: {exc}")
        except Exception:
            pass
        raise
    return {
        "action": "DISPATCHED",
        "task": plan["task"],
        "workflow": plan["workflow"],
        "state": state,
        "inputs": plan["inputs"],
        "publication_allowed": False,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo-root", type=Path, default=Path.cwd())
    parser.add_argument("--repository", required=True)
    parser.add_argument("--token", required=True)
    parser.add_argument("--task", choices=sorted(TASKS), required=True)
    parser.add_argument("--class-no", choices=("all", "6", "7", "8"), default="all")
    parser.add_argument("--book-pair-id", default="all")
    parser.add_argument("--analysis-mode", default="prepare_only")
    parser.add_argument("--vision-model", default="qwen2.5vl:3b")
    parser.add_argument("--checkpoint-batch-size", default="10")
    parser.add_argument("--max-parallel", type=int, default=2)
    parser.add_argument("--generation-mode", choices=("run", "resume"), default="run")
    parser.add_argument("--source-book-id", default="all")
    parser.add_argument("--generation-model", default="qwen3.5:4b")
    parser.add_argument("--max-model-calls", type=int, default=6)
    parser.add_argument("--checkpoint-every", type=int, default=2)
    parser.add_argument("--confirm-expensive-processing", action="store_true")
    parser.add_argument("--allow-experimental-model", action="store_true")
    parser.add_argument("--cache-language", choices=("both", "hindi", "english"), default="both")
    parser.add_argument("--cache-class-no", type=int, default=0)
    parser.add_argument("--cache-download-artifacts", action="store_true")
    parser.add_argument("--cache-book-code", default="")
    parser.add_argument("--cache-max-books", type=int, default=0)
    parser.add_argument("--cache-refresh", action="store_true")
    parser.add_argument("--cache-download-workers", type=int, default=2)
    parser.add_argument("--cache-push-batch-size", type=int, default=2)
    parser.add_argument("--cache-retry-rounds", type=int, default=3)
    args = parser.parse_args(argv)
    try:
        values = vars(args).copy()
        values["class_no"] = values.pop("class_no")
        result = start_and_dispatch(
            args.repo_root, args.repository, args.token, values,
        )
        print(json.dumps(result, ensure_ascii=False, indent=2))
        return 0
    except (OSError, ValueError, RuntimeError, TypeError) as exc:
        print(f"Textbook task dispatcher stopped safely: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
