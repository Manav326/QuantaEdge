#!/usr/bin/env python3
"""Continue the manual textbook pipeline only after source-bound stage completion."""
from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any, Callable

# Direct execution sets sys.path[0] to scripts/, not the repository root.
REPO_ROOT = Path(__file__).resolve().parents[1]
if str(REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(REPO_ROOT))

from scripts.textbook_operations_control import CONTROL_PATH, validate_state

REPO_API_VERSION = "2022-11-28"
MIRROR_WORKFLOW = "Mirror verified textbook extraction artifact to main"
COORDINATOR_WORKFLOW = "Resume Class 6–8 Layer 4–5 checkpoints"
GENERATION_WORKFLOW = "Run or resume Class 6–8 bilingual Layers 6–8 matrix"
CACHE_WORKFLOW = "QuantaEdge Textbook Cache"
V3_INPUTS_WORKFLOW = "Process Class 6–8 Textbooks in English and Hindi"


def read_control(repo: Path) -> dict[str, Any]:
    path = repo / CONTROL_PATH
    try:
        return validate_state(json.loads(path.read_text(encoding="utf-8")))
    except (OSError, UnicodeError, json.JSONDecodeError) as exc:
        raise RuntimeError(f"Cannot read restored textbook operations-control state: {exc}") from exc


def read_layer45_control(repo: Path) -> dict[str, Any]:
    path = repo / "data/textbook-content-pipeline/resume-control.v1.json"
    try:
        value = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, UnicodeError, json.JSONDecodeError) as exc:
        raise RuntimeError(f"Cannot read the restored Layer 4–5 completion state: {exc}") from exc
    if value.get("schema_version") != "quantaedge.textbook-layer45-resume-control.v1":
        raise RuntimeError("Layer 4–5 completion state schema mismatch.")
    return value


def run_control_action(repo: Path, action: str, reason: str = "") -> dict[str, Any]:
    command = [
        sys.executable, str(repo / "scripts" / "textbook_operations_control.py"),
        action, "--repo-root", str(repo), "--reason", reason,
    ]
    result = subprocess.run(command, cwd=repo, text=True, capture_output=True)
    if result.returncode != 0:
        raise RuntimeError((result.stderr or result.stdout or f"control action {action} failed").strip())
    try:
        return json.loads(result.stdout)
    except json.JSONDecodeError as exc:
        raise RuntimeError(f"Control action {action} returned invalid JSON.") from exc


def class_scope(state: dict[str, Any]) -> str:
    classes = sorted(set(int(value) for value in state.get("classes", [6, 7, 8])))
    if classes == [6, 7, 8]:
        return "all"
    if len(classes) == 1 and classes[0] in {6, 7, 8}:
        return str(classes[0])
    raise RuntimeError("The configured class scope cannot be represented by the matrix dispatcher.")


def dispatch_workflow(
    repository: str,
    workflow_file: str,
    inputs: dict[str, Any],
    token: str,
    *,
    opener: Callable[..., Any] = urllib.request.urlopen,
) -> None:
    payload = json.dumps({"ref": "main", "inputs": inputs}, separators=(",", ":")).encode("utf-8")
    request = urllib.request.Request(
        f"https://api.github.com/repos/{repository}/actions/workflows/{workflow_file}/dispatches",
        data=payload,
        headers={
            "Authorization": f"Bearer {token}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": REPO_API_VERSION,
            "Content-Type": "application/json",
        },
        method="POST",
    )
    try:
        with opener(request, timeout=30) as response:
            status = getattr(response, "status", 200)
            if status != 204:
                raise RuntimeError(f"Workflow dispatch returned HTTP {status}.")
    except urllib.error.HTTPError as exc:
        detail = exc.read(2048).decode("utf-8", errors="replace")
        raise RuntimeError(f"Workflow dispatch failed with HTTP {exc.code}: {detail}") from exc


def _generation_inputs(state: dict[str, Any], mode: str) -> dict[str, Any]:
    if state.get("allow_experimental_model") is not True:
        raise RuntimeError("The saved operator state does not contain explicit experimental-model consent.")
    return {
        "mode": mode,
        "class_no": class_scope(state),
        "source_book_id": str(state.get("source_book_id") or "all"),
        "generation_model": state["generation_model"],
        "max_model_calls": int(state["max_model_calls"]),
        "checkpoint_every": str(state["checkpoint_every"]),
        "max_parallel": str(state["max_parallel"]),
        "allow_experimental_model": True,
    }


def _dispatch_layer45(repository: str, state: dict[str, Any], token: str,
                      dispatch: Callable[..., Any]) -> None:
    if state.get("stage") not in {"all", "layers_1_5"}:
        return
    inputs = {
        "operation": "process",
        "class_no": "all",
        "analysis_mode": "analyze_all",
        "vision_model": state["vision_model"],
        "checkpoint_batch_size": str(state["checkpoint_batch_size"]),
        "max_parallel": str(state["max_parallel"]),
    }
    dispatch(repository, "textbook-visual-candidates-v3.yml", inputs, token)


def _dispatch_layers68(repository: str, state: dict[str, Any], token: str,
                       dispatch: Callable[..., Any], mode: str) -> None:
    if state.get("stage") not in {"all", "layers_6_8"}:
        return
    dispatch(repository, "textbook-layers-6-8-matrix.yml", _generation_inputs(state, mode), token)


def process_event(
    repo: Path,
    *,
    repository: str,
    workflow_name: str,
    conclusion: str,
    token: str,
    dispatch: Callable[..., Any] = dispatch_workflow,
    reconcile_generation: Callable[..., dict[str, Any]] | None = None,
) -> dict[str, Any]:
    """Make a deterministic continuation decision; inference itself stays in child workflows."""
    known = {MIRROR_WORKFLOW, COORDINATOR_WORKFLOW, GENERATION_WORKFLOW, CACHE_WORKFLOW, V3_INPUTS_WORKFLOW}
    if workflow_name not in known:
        return {"action": "NOOP", "reason": f"Workflow {workflow_name!r} is not a continuation source."}
    if conclusion == "skipped":
        # A skipped optional child can arrive before the first Start creates the
        # control file. Ignore it without reading or mutating the safe default state.
        return {
            "action": "NOOP_SKIPPED_SOURCE",
            "reason": f"{workflow_name} was skipped; no stage progress or failure is inferred.",
        }

    state = read_control(repo.resolve())
    if state["status"] != "RUNNING":
        return {"action": "NOOP", "reason": f"Global control state is {state['status']}."}
    if conclusion != "success":
        updated = run_control_action(
            repo.resolve(), "fail",
            f"{workflow_name} completed with conclusion={conclusion}; inspect the run and resume only after review.",
        )
        return {"action": "MARKED_FAILED", "state": updated}

    if workflow_name == MIRROR_WORKFLOW:
        if state["stage"] == "extraction":
            updated = run_control_action(repo.resolve(), "complete", "The selected bilingual extraction artifacts were mirrored and validated.")
            return {"action": "COMPLETE_EXTRACTION", "state": updated}
        _dispatch_layer45(repository, state, token, dispatch)
        return {"action": "DISPATCH_LAYERS_1_5", "class_scope": "all"}

    if workflow_name == CACHE_WORKFLOW:
        if state["stage"] != "cache":
            return {"action": "NOOP", "reason": f"Cache completed while global stage was {state['stage']}."}
        updated = run_control_action(repo.resolve(), "complete", "The selected whole-book source-cache task completed.")
        return {"action": "COMPLETE_SOURCE_CACHE", "state": updated}

    if workflow_name == V3_INPUTS_WORKFLOW:
        task = str(state.get("task") or "")
        if task in {"rebuild_corrections", "prepare_layers_1_5:prepare_only", "prepare_layers_1_5:resume_preparation"}:
            updated = run_control_action(
                repo.resolve(), "complete",
                f"Manual task {task} completed. No model publication or approval was enabled.",
            )
            return {"action": "COMPLETE_LAYERS_1_5_TASK", "task": task, "state": updated}
        if task in {"repair_layers_4_5", "prepare_layers_1_5:analyze_all"}:
            layer45 = read_layer45_control(repo.resolve())
            if layer45.get("active") is True or layer45.get("status") != "COMPLETE":
                return {
                    "action": "WAIT_FOR_LAYER45",
                    "layer45_status": layer45.get("status"),
                    "active": layer45.get("active"),
                }
            updated = run_control_action(
                repo.resolve(), "complete",
                f"Manual Layer 4–5 task {task} completed with source-bound terminal checkpoints.",
            )
            return {"action": "COMPLETE_LAYERS_1_5_TASK", "task": task, "state": updated}
        return {"action": "NOOP", "reason": "Core Layer 1–5 workflow completed; its coordinator remains responsible for any continuation."}

    if workflow_name == COORDINATOR_WORKFLOW:
        layer45 = read_layer45_control(repo.resolve())
        if layer45.get("active") is True or layer45.get("status") != "COMPLETE":
            return {
                "action": "WAIT_FOR_LAYER45",
                "layer45_status": layer45.get("status"),
                "active": layer45.get("active"),
            }
        if state["stage"] == "layers_1_5":
            updated = run_control_action(repo.resolve(), "complete", "All eight bilingual Class 6–8 Layer 4–5 source pairs passed terminal coverage reconciliation.")
            return {"action": "COMPLETE_LAYERS_1_5", "state": updated}
        if state["stage"] == "all":
            _dispatch_layers68(repository, state, token, dispatch, "run")
            return {"action": "DISPATCH_LAYERS_6_8", "mode": "run", "class_scope": "all"}
        return {"action": "NOOP", "reason": f"Stage {state['stage']} does not continue after Layer 4–5."}

    if reconcile_generation is None:
        from scripts.reconcile_textbook_layers_6_8_matrix import reconcile as reconcile_generation

    selected_book = str(state.get("source_book_id") or "all")
    if selected_book == "all":
        report = reconcile_generation(repo.resolve(), class_scope(state), state["generation_model"])
    else:
        report = reconcile_generation(
            repo.resolve(), class_scope(state), state["generation_model"],
            source_book_id=selected_book,
        )
    if report.get("all_terminal") is True:
        updated = run_control_action(
            repo.resolve(), "complete",
            "All selected whole-book Layers 6–8 checkpoints are source-bound and terminal. All generated outputs remain subject to human review; publication is disabled.",
        )
        return {"action": "COMPLETE_GENERATION", "reconciliation": report, "state": updated}

    updated = run_control_action(
        repo.resolve(), "advance_round",
        f"Source-bound reconciliation found {report.get('source_books_pending')} books with resumable or missing segments.",
    )
    if updated.get("status") != "RUNNING":
        return {
            "action": "PAUSED_AT_AUTOMATIC_RESUME_LIMIT",
            "reconciliation": report,
            "state": updated,
        }

    _dispatch_layers68(repository, updated, token, dispatch, "resume")
    return {
        "action": "DISPATCH_LAYERS_6_8_RESUME",
        "reconciliation": report,
        "state": updated,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo-root", type=Path, default=Path.cwd())
    parser.add_argument("--repository", default=os.environ.get("GITHUB_REPOSITORY", ""))
    parser.add_argument("--workflow-name", default=os.environ.get("WORKFLOW_NAME", ""))
    parser.add_argument("--conclusion", default=os.environ.get("WORKFLOW_CONCLUSION", ""))
    parser.add_argument("--token", default=os.environ.get("GH_TOKEN", ""))
    args = parser.parse_args(argv)
    try:
        if not args.repository or "/" not in args.repository or not args.workflow_name or not args.token:
            raise ValueError("repository, workflow-name and GH_TOKEN are required.")
        result = process_event(
            args.repo_root, repository=args.repository, workflow_name=args.workflow_name,
            conclusion=args.conclusion, token=args.token,
        )
        print(json.dumps(result, ensure_ascii=False, indent=2))
        return 0
    except (OSError, ValueError, RuntimeError, subprocess.CalledProcessError) as exc:
        print(f"Textbook continuation stopped safely: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
