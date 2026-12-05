#!/usr/bin/env python3
"""Global cooperative start/pause/resume/stop gate for textbook processing workers."""
from __future__ import annotations

import argparse
import json
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

SCHEMA = "quantaedge.textbook-operations-control.v1"
DEFAULT_BRANCH = "automation/textbook-pipeline-state"
CONTROL_PATH = "data/textbook-content-pipeline/operations-control.v1.json"
ACTIVE_STATES = {"RUNNING"}
REQUEST_STATES = {"PAUSE_REQUESTED", "STOP_REQUESTED"}
TERMINAL_STATES = {"PAUSED", "STOPPED", "COMPLETE", "FAILED"}
STAGES = {"all", "extraction", "layers_1_5", "layers_6_8", "benchmark", "cache"}


class ControlError(RuntimeError):
    """Fail-closed control-state or state-branch error."""


def utc_now() -> str:
    return datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")


def git(repo: Path, *args: str, check: bool = True) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        ["git", *args], cwd=repo, text=True, capture_output=True, check=check
    )


def default_state() -> dict[str, Any]:
    now = utc_now()
    return {
        "schema_version": SCHEMA,
        "status": "PAUSED",
        "stage": "all",
        "classes": [6, 7, 8],
        "generation": 0,
        "max_parallel": 2,
        "vision_model": "qwen2.5vl:3b",
        "generation_model": "qwen3.5:4b",
        "source_book_id": "all",
        "max_model_calls": 6,
        "checkpoint_every": 2,
        "checkpoint_batch_size": "10",
        "allow_experimental_model": False,
        "automatic_resume_rounds_completed": 0,
        "max_automatic_resume_rounds": 3,
        "requested_action": "pause",
        "reason": "Initial safe default; a manual operator Start is required.",
        "created_at": now,
        "updated_at": now,
        "started_at": None,
        "pause_requested_at": now,
        "stop_requested_at": None,
        "last_checkpoint_at": None,
        "last_worker_run_id": None,
        "automatic_launch_enabled": False,
        "publication_allowed": False,
    }


def validate_state(value: Any) -> dict[str, Any]:
    if not isinstance(value, dict) or value.get("schema_version") != SCHEMA:
        raise ControlError("Textbook operations-control schema is missing or unsupported.")
    if value.get("status") not in {
        "IDLE", "RUNNING", "PAUSE_REQUESTED", "PAUSED",
        "STOP_REQUESTED", "STOPPED", "COMPLETE", "FAILED",
    }:
        raise ControlError("Textbook operations-control status is invalid.")
    if value.get("stage") not in STAGES:
        raise ControlError("Textbook operations-control stage is invalid.")
    if value.get("publication_allowed") is not False:
        raise ControlError("The textbook operations control must never authorize publication.")
    if value.get("automatic_launch_enabled") is not False:
        raise ControlError("Automatic textbook launch is not supported; manual start is required.")
    if not isinstance(value.get("allow_experimental_model", False), bool):
        raise ControlError("allow_experimental_model must be a boolean.")
    if not 1 <= int(value.get("max_model_calls", 6)) <= 20:
        raise ControlError("Stored max_model_calls must be in 1..20.")
    if int(value.get("checkpoint_every", 2)) not in {1, 2, 3, 5}:
        raise ControlError("Stored checkpoint_every must be one of 1, 2, 3 or 5.")
    if str(value.get("checkpoint_batch_size", "10")) not in {"5", "10"}:
        raise ControlError("Stored checkpoint_batch_size must be 5 or 10.")
    if not str(value.get("generation_model", "")).strip() or not str(value.get("vision_model", "")).strip():
        raise ControlError("Stored local model tags must be non-empty.")
    return value


def local_state(repo: Path) -> dict[str, Any]:
    path = repo / CONTROL_PATH
    if not path.is_file():
        return default_state()
    try:
        return validate_state(json.loads(path.read_text(encoding="utf-8")))
    except (OSError, UnicodeError, json.JSONDecodeError) as exc:
        raise ControlError(f"Cannot read operations-control file: {exc}") from exc


def remote_state(repo: Path, branch: str = DEFAULT_BRANCH) -> dict[str, Any]:
    """Read the latest operator state without restoring/overwriting worker files."""
    refspec = f"+refs/heads/{branch}:refs/remotes/origin/{branch}"
    fetched = git(repo, "fetch", "--no-tags", "origin", refspec, check=False)
    if fetched.returncode != 0:
        detail = (fetched.stderr or fetched.stdout or "git fetch failed").strip()
        raise ControlError(f"Cannot refresh the global operations lock; refusing new work: {detail}")
    ref = f"refs/remotes/origin/{branch}"
    result = git(repo, "show", f"{ref}:{CONTROL_PATH}", check=False)
    if result.returncode != 0:
        # A not-yet-created control document is deliberately treated as paused.
        return default_state()
    try:
        return validate_state(json.loads(result.stdout))
    except (json.JSONDecodeError, ControlError) as exc:
        raise ControlError(f"Latest operations-control state is invalid: {exc}") from exc


def save_state(repo: Path, value: dict[str, Any], message: str, extra_paths: list[str] | None = None) -> dict[str, Any]:
    path = repo / CONTROL_PATH
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(path.suffix + ".tmp")
    temporary.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    temporary.replace(path)
    command = [
        sys.executable, str(repo / "scripts" / "persist_textbook_pipeline_state.py"),
        "commit", "--repo-root", str(repo), "--message", message, "--paths",
        CONTROL_PATH, *(extra_paths or []),
    ]
    subprocess.run(command, cwd=repo, check=True)
    return value


def update_legacy_resume_control(repo: Path, *, active: bool, reason: str) -> list[str]:
    """Keep the legacy Layer 4–5 coordinator behind the global operator lock."""
    path = repo / "data/textbook-content-pipeline/resume-control.v1.json"
    if not path.is_file():
        return []
    try:
        value = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, UnicodeError, json.JSONDecodeError) as exc:
        raise ControlError(f"Cannot read legacy Layer 4–5 resume control: {exc}") from exc
    if value.get("schema_version") != "quantaedge.textbook-layer45-resume-control.v1":
        raise ControlError("Legacy Layer 4–5 resume-control schema mismatch.")
    value["active"] = active
    value["status"] = "IN_PROGRESS" if active else "PAUSED_BY_USER"
    value["updated_at"] = utc_now()
    value["operator_control_reason"] = reason
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return ["data/textbook-content-pipeline/resume-control.v1.json"]


def change_state(repo: Path, action: str, *, stage: str = "all",
                 classes: list[int] | None = None, max_parallel: int = 2,
                 reason: str = "", allow_experimental_model: bool = False,
                 generation_model: str = "qwen3.5:4b", vision_model: str = "qwen2.5vl:3b",
                 max_model_calls: int = 6, checkpoint_every: int = 2,
                 checkpoint_batch_size: str = "10",
                 max_automatic_resume_rounds: int = 3, task: str = "",
                 source_book_id: str = "all") -> dict[str, Any]:
    """Apply a guarded operator transition; never kills a worker process."""
    current = local_state(repo)
    status = current["status"]
    now = utc_now()

    if action in {"start", "resume"}:
        if status in {"RUNNING", "PAUSE_REQUESTED", "STOP_REQUESTED"}:
            raise ControlError(f"Cannot {action}: current system state is {status}; reconcile workers first.")
        if action == "resume" and status not in {"PAUSED", "STOPPED"}:
            raise ControlError(f"Resume is valid only from PAUSED or STOPPED, not {status}.")
        if action == "start" and status not in {"IDLE", "PAUSED", "STOPPED", "COMPLETE", "FAILED"}:
            raise ControlError(f"Start is not valid from {status}.")
        if stage not in STAGES:
            raise ControlError(f"Unsupported textbook stage: {stage}")
        if max_parallel not in {1, 2, 4, 8}:
            raise ControlError("max_parallel must be one of 1, 2, 4 or 8.")
        if not 1 <= max_model_calls <= 20:
            raise ControlError("max_model_calls must be in 1..20.")
        if checkpoint_every not in {1, 2, 3, 5}:
            raise ControlError("checkpoint_every must be one of 1, 2, 3 or 5.")
        if str(checkpoint_batch_size) not in {"5", "10"}:
            raise ControlError("checkpoint_batch_size must be 5 or 10.")
        if not 1 <= max_automatic_resume_rounds <= 10:
            raise ControlError("max_automatic_resume_rounds must be in 1..10.")
        if not str(generation_model).strip() or not str(vision_model).strip():
            raise ControlError("Model tags must be non-empty.")
        if stage in {"all", "layers_6_8"} and not allow_experimental_model:
            raise ControlError("Explicit allow_experimental_model acknowledgement is required for generation stages.")
        selected = sorted(set(classes or [6, 7, 8]))
        if not selected or any(item not in {6, 7, 8} for item in selected):
            raise ControlError("Class scope must contain one or more of Classes 6, 7 or 8.")
        if stage in {"all", "layers_1_5"} and selected != [6, 7, 8]:
            raise ControlError(
                "The coordinated extraction and Layers 1-5 resume controller is class-wide. "
                "Select all Classes 6-8, or run a single stage without the global coordinator."
            )
        value = dict(current)
        value.update({
            "status": "RUNNING",
            "stage": stage,
            "classes": sorted(set(selected)),
            "generation": int(current.get("generation", 0)) + 1,
            "task": str(task or "").strip(),
            "source_book_id": str(source_book_id or "all").strip(),
            "max_parallel": max_parallel,
            "generation_model": str(generation_model).strip(),
            "vision_model": str(vision_model).strip(),
            "max_model_calls": max_model_calls,
            "checkpoint_every": checkpoint_every,
            "checkpoint_batch_size": str(checkpoint_batch_size),
            "allow_experimental_model": allow_experimental_model,
            "automatic_resume_rounds_completed": 0,
            "max_automatic_resume_rounds": max_automatic_resume_rounds,
            "requested_action": action,
            "reason": reason or f"Manual operator {action}.",
            "updated_at": now,
            "started_at": now,
            "pause_requested_at": None,
            "stop_requested_at": None,
            "last_checkpoint_at": None,
            "publication_allowed": False,
            "automatic_launch_enabled": False,
        })
        legacy_paths = []
        if stage in {"all", "layers_1_5"}:
            legacy_paths = update_legacy_resume_control(repo, active=True, reason=str(value.get("reason") or ""))
        return save_state(repo, value, f"ops(textbooks): {action} generation {value['generation']}", legacy_paths)

    if action in {"pause", "stop_all"}:
        if status == "STOP_REQUESTED" and action == "pause":
            raise ControlError("Pause cannot downgrade a stop request; reconcile the stop before restarting.")
        if status == "STOP_REQUESTED" and action == "stop_all":
            return current
        if status not in {"RUNNING", "PAUSE_REQUESTED"}:
            target = "PAUSED" if action == "pause" else "STOPPED"
            value = dict(current)
            value.update({
                "status": target,
                "requested_action": action,
                "reason": reason or f"Manual operator {action}; no active worker was known.",
                "updated_at": now,
            })
        else:
            target = "PAUSE_REQUESTED" if action == "pause" else "STOP_REQUESTED"
            value = dict(current)
            value.update({
                "status": target,
                "requested_action": action,
                "reason": reason or f"Manual operator {action}; workers must checkpoint and yield.",
                "updated_at": now,
                "pause_requested_at": now if action == "pause" else value.get("pause_requested_at"),
                "stop_requested_at": now if action == "stop_all" else value.get("stop_requested_at"),
            })
        legacy_paths = update_legacy_resume_control(repo, active=False, reason=str(value.get("reason") or ""))
        return save_state(repo, value, f"ops(textbooks): request {action}", legacy_paths)

    if action == "advance_round":
        if status != "RUNNING":
            raise ControlError(f"Cannot advance automatic resume round from state {status}.")
        completed = int(current.get("automatic_resume_rounds_completed", 0)) + 1
        maximum = int(current.get("max_automatic_resume_rounds", 3))
        value = dict(current)
        value["automatic_resume_rounds_completed"] = completed
        value["updated_at"] = now
        value["last_checkpoint_at"] = now
        if completed >= maximum:
            value["status"] = "PAUSED"
            value["requested_action"] = "pause_after_budget"
            value["reason"] = f"Reached {maximum} automatic Layers 6–8 generation rounds. Checkpoints are preserved; manual Resume is required."
            legacy_paths = update_legacy_resume_control(repo, active=False, reason=value["reason"])
        else:
            value["reason"] = f"Automatic generation round {completed} of {maximum} completed; remaining source-bound checkpoints may be resumed."
            legacy_paths = []
        result = save_state(repo, value, f"ops(textbooks): record automatic generation round {completed}", legacy_paths)
        result["continue"] = result["status"] == "RUNNING"
        return result

    if action in {"complete", "fail"}:
        if status != "RUNNING":
            raise ControlError(f"Cannot mark the pipeline {action} from state {status}.")
        value = dict(current)
        value.update({
            "status": "COMPLETE" if action == "complete" else "FAILED",
            "requested_action": action,
            "reason": reason or (
                "All selected source editions reached their bounded generation terminal state; drafts still require human review."
                if action == "complete" else "The orchestrated textbook pipeline failed; inspect the latest workflow run."
            ),
            "updated_at": now,
            "last_checkpoint_at": now,
            "publication_allowed": False,
        })
        legacy_paths = update_legacy_resume_control(
            repo, active=False, reason=str(value.get("reason") or "")
        ) if value.get("stage") in {"all", "layers_1_5"} else []
        message = f"ops(textbooks): mark pipeline {action}"
        return save_state(repo, value, message, legacy_paths) if legacy_paths else save_state(repo, value, message)

    if action == "reconcile":
        if status not in REQUEST_STATES:
            return current
        target = "PAUSED" if status == "PAUSE_REQUESTED" else "STOPPED"
        value = dict(current)
        value.update({
            "status": target,
            "updated_at": now,
            "last_checkpoint_at": now,
            "reason": (str(current.get("reason") or "") + " All matching GitHub Actions workers have completed.").strip(),
        })
        return save_state(repo, value, f"ops(textbooks): reconcile {target.lower()} after workers exit")

    if action == "status":
        return current
    raise ControlError(f"Unknown operations-control action: {action}")


def poll_control(repo: Path, stage: str = "all", *, branch: str = DEFAULT_BRANCH) -> dict[str, Any]:
    """Refresh the shared control lock for a worker safe-point decision."""
    state = remote_state(repo, branch)
    allowed_stage = state.get("stage", "all")
    compatible_stages = set(STAGES) if allowed_stage == "all" else {allowed_stage}
    if allowed_stage == "layers_6_8":
        compatible_stages.add("benchmark")
    if stage not in compatible_stages:
        raise ControlError(
            f"Textbook operations are scoped to {allowed_stage}, not {stage}."
        )
    return {
        "continue": state["status"] == "RUNNING",
        "status": state["status"],
        "generation": state.get("generation", 0),
        "reason": state.get("reason", ""),
        "state": state,
    }


def guard(repo: Path, stage: str = "all", *, branch: str = DEFAULT_BRANCH) -> dict[str, Any]:
    """Refresh the shared state branch and return the lock only while it allows this stage."""
    decision = poll_control(repo, stage, branch=branch)
    if not decision["continue"]:
        raise ControlError(
            f"Textbook processing is not RUNNING (status={decision['status']}). "
            "No new model call or work unit was started; the current checkpoint is preserved."
        )
    return decision["state"]


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("start", "resume", "pause", "stop_all", "status", "reconcile", "complete", "fail", "advance_round", "guard"))
    parser.add_argument("--repo-root", type=Path, default=Path.cwd())
    parser.add_argument("--stage", choices=sorted(STAGES), default="all")
    parser.add_argument("--classes", type=int, nargs="+", choices=(6, 7, 8), default=[6, 7, 8])
    parser.add_argument("--max-parallel", type=int, choices=(1, 2, 4, 8), default=2)
    parser.add_argument("--allow-experimental-model", action="store_true")
    parser.add_argument("--generation-model", default="qwen3.5:4b")
    parser.add_argument("--vision-model", default="qwen2.5vl:3b")
    parser.add_argument("--max-model-calls", type=int, default=6)
    parser.add_argument("--checkpoint-every", type=int, choices=(1, 2, 3, 5), default=2)
    parser.add_argument("--checkpoint-batch-size", choices=("5", "10"), default="10")
    parser.add_argument("--max-automatic-resume-rounds", type=int, default=3)
    parser.add_argument("--task", default="")
    parser.add_argument("--source-book-id", default="all")
    parser.add_argument("--branch", default=DEFAULT_BRANCH)
    parser.add_argument("--reason", default="")
    args = parser.parse_args(argv)
    try:
        repo = args.repo_root.resolve()
        if args.action == "guard":
            state = guard(repo, args.stage, branch=args.branch)
        elif args.action == "status":
            state = remote_state(repo, args.branch)
        else:
            state = change_state(
                repo, args.action, stage=args.stage, classes=args.classes,
                max_parallel=args.max_parallel, reason=args.reason,
                allow_experimental_model=args.allow_experimental_model,
                generation_model=args.generation_model, vision_model=args.vision_model,
                max_model_calls=args.max_model_calls, checkpoint_every=args.checkpoint_every,
                checkpoint_batch_size=args.checkpoint_batch_size,
                max_automatic_resume_rounds=args.max_automatic_resume_rounds,
                task=args.task,
                source_book_id=args.source_book_id,
            )
        print(json.dumps(state, ensure_ascii=False, sort_keys=True))
        return 0
    except (OSError, ValueError, RuntimeError, subprocess.CalledProcessError) as exc:
        print(f"Textbook operations control stopped safely: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
