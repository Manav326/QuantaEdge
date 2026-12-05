#!/usr/bin/env python3
"""Optional local Ollama vision analysis for a visual-inventory sidecar.

Uses Ollama's native /api/chat endpoint with image inputs. It writes a separate
analysis sidecar and never edits the source inventory, PDF, page JSONL, or lesson data.
"""
from __future__ import annotations

from datetime import datetime, timezone
import argparse
import base64
import hashlib
import io
import json
import mimetypes
import math
import os
import shutil
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any

SUPPORTED_IMAGE_TYPES = {"image/jpeg", "image/png", "image/webp"}

ANALYSIS_RESPONSE_SCHEMA = {
    "type": "object",
    "properties": {
        "visual_summary": {"type": "string", "minLength": 1},
        "visual_type": {"type": "string", "enum": ["diagram", "chart", "graph", "table", "map", "cartoon", "photo", "illustration", "equation", "page_with_multiple_visuals", "other", "uncertain"]},
        "visible_text": {"type": "array", "items": {"type": "string"}, "maxItems": 30},
        "concepts": {"type": "array", "items": {"type": "string"}, "maxItems": 20},
        "context_relation": {"type": "string"},
        "limitations": {"type": "array", "items": {"type": "string"}, "maxItems": 20},
    },
    "required": ["visual_summary", "visual_type", "visible_text", "concepts", "context_relation", "limitations"],
    "additionalProperties": False,
}
MODEL_IMAGE_PREPROCESS_VERSION = "max-edge-960-jpeg-q82-v1"
MAX_ASSET_ANALYSIS_ATTEMPTS = 3


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()



def _read_proc_values(path: Path) -> dict[str, int]:
    """Read numeric values from Linux proc/cgroup files without optional packages."""
    values: dict[str, int] = {}
    try:
        for line in Path(path).read_text(encoding="utf-8").splitlines():
            parts = line.split()
            if len(parts) < 2:
                continue
            try:
                values[parts[0].rstrip(":")] = int(parts[1])
            except ValueError:
                continue
    except (OSError, UnicodeError):
        pass
    return values


def _format_bytes(value: int | None) -> str:
    if value is None or value < 0:
        return "n/a"
    amount = float(value)
    for unit in ("B", "KiB", "MiB", "GiB", "TiB"):
        if amount < 1024.0 or unit == "TiB":
            return f"{amount:.1f} {unit}"
        amount /= 1024.0
    return f"{amount:.1f} TiB"


def resource_snapshot() -> dict[str, Any]:
    """Return best-effort runner RAM, process RSS, swap, CPU and workspace disk stats."""
    result: dict[str, Any] = {"cpu_count": os.cpu_count() or 1}

    meminfo = _read_proc_values(Path("/proc/meminfo"))
    total_kib = meminfo.get("MemTotal")
    available_kib = meminfo.get("MemAvailable")
    if total_kib is not None and available_kib is not None:
        result["ram_total_bytes"] = total_kib * 1024
        result["ram_available_bytes"] = available_kib * 1024
        result["ram_used_bytes"] = max(0, (total_kib - available_kib) * 1024)
        result["ram_used_percent"] = round(100 * (total_kib - available_kib) / total_kib, 1) if total_kib else None
    swap_total_kib, swap_free_kib = meminfo.get("SwapTotal"), meminfo.get("SwapFree")
    if swap_total_kib is not None and swap_free_kib is not None:
        result["swap_total_bytes"] = swap_total_kib * 1024
        result["swap_used_bytes"] = max(0, (swap_total_kib - swap_free_kib) * 1024)

    process_status = _read_proc_values(Path("/proc/self/status"))
    if "VmRSS" in process_status:
        result["python_rss_bytes"] = process_status["VmRSS"] * 1024
    if "VmHWM" in process_status:
        result["python_peak_rss_bytes"] = process_status["VmHWM"] * 1024

    # cgroup values, when exposed by the runner, help identify container/job limits.
    cgroup_candidates = (
        (Path("/sys/fs/cgroup/memory.current"), Path("/sys/fs/cgroup/memory.max")),
        (Path("/sys/fs/cgroup/memory/memory.usage_in_bytes"), Path("/sys/fs/cgroup/memory/memory.limit_in_bytes")),
    )
    for used_path, limit_path in cgroup_candidates:
        try:
            used_raw = used_path.read_text(encoding="utf-8").strip()
            limit_raw = limit_path.read_text(encoding="utf-8").strip()
            if not used_raw.isdigit() or not limit_raw.isdigit():
                continue
            used_bytes, limit_bytes = int(used_raw), int(limit_raw)
            # Large sentinel limits mean the cgroup has no meaningful cap.
            if 0 < limit_bytes < (1 << 60):
                result["cgroup_used_bytes"] = used_bytes
                result["cgroup_limit_bytes"] = limit_bytes
                result["cgroup_used_percent"] = round(100 * used_bytes / limit_bytes, 1)
                break
        except (OSError, UnicodeError):
            continue

    try:
        disk = shutil.disk_usage(Path.cwd())
        result["disk_total_bytes"] = disk.total
        result["disk_used_bytes"] = disk.used
        result["disk_free_bytes"] = disk.free
    except OSError:
        pass

    try:
        result["load_average"] = os.getloadavg()
    except (AttributeError, OSError):
        pass
    return result


def format_resource_status(snapshot: dict[str, Any] | None = None) -> str:
    """Format a compact, readable resource line for Actions logs."""
    values = snapshot if snapshot is not None else resource_snapshot()
    parts: list[str] = []
    if "ram_total_bytes" in values:
        parts.append(
            f"Runner RAM {_format_bytes(values.get('ram_used_bytes'))}/"
            f"{_format_bytes(values.get('ram_total_bytes'))} used "
            f"({_format_bytes(values.get('ram_available_bytes'))} available, "
            f"{values.get('ram_used_percent', 'n/a')}%)"
        )
    else:
        parts.append("Runner RAM unavailable on this platform")
    if "python_rss_bytes" in values:
        parts.append(f"Analyzer process {_format_bytes(values['python_rss_bytes'])} RSS")
    if "cgroup_limit_bytes" in values:
        parts.append(
            f"Job/container memory {_format_bytes(values['cgroup_used_bytes'])}/"
            f"{_format_bytes(values['cgroup_limit_bytes'])} "
            f"({values['cgroup_used_percent']}%)"
        )
    if "swap_total_bytes" in values:
        parts.append(
            f"Swap {_format_bytes(values['swap_used_bytes'])}/"
            f"{_format_bytes(values['swap_total_bytes'])} used"
        )
    parts.append(f"CPU cores {values.get('cpu_count', 'n/a')}")
    if "load_average" in values:
        parts.append("load avg " + "/".join(f"{x:.2f}" for x in values["load_average"]))
    if "disk_free_bytes" in values:
        parts.append(
            f"Workspace disk {_format_bytes(values['disk_free_bytes'])} free/"
            f"{_format_bytes(values['disk_total_bytes'])}"
        )
    return "[resources] " + " | ".join(parts)


def _json_object_from_response(value: Any) -> dict[str, Any]:
    if not isinstance(value, dict):
        raise ValueError("Vision model response must be a JSON object.")
    keys = ("visual_summary", "visual_type", "visible_text", "concepts", "context_relation", "limitations")
    if not all(key in value for key in keys):
        raise ValueError("Vision model response is missing required fields.")
    if not isinstance(value["visual_summary"], str) or not value["visual_summary"].strip():
        raise ValueError("visual_summary must be non-empty text.")
    allowed_types = {"diagram", "chart", "graph", "table", "map", "cartoon", "photo",
                     "illustration", "equation", "page_with_multiple_visuals", "other", "uncertain"}
    if value["visual_type"] not in allowed_types:
        raw_type = value["visual_type"]
        if not isinstance(raw_type, str) or not raw_type.strip():
            raise ValueError("visual_type must be a non-empty string.")
        value = dict(value)
        value["visual_type"] = "uncertain"
        limitations = value.get("limitations")
        if not isinstance(limitations, list):
            raise ValueError("limitations must be a list when visual_type is normalized.")
        value["limitations"] = limitations + [f"Unrecognized model visual_type {raw_type[:80]!r}; conservatively normalized to uncertain."]
    for key in ("visible_text", "concepts", "limitations"):
        if not isinstance(value[key], list) or not all(isinstance(item, str) for item in value[key]):
            raise ValueError(f"{key} must be a list of strings.")
    if not isinstance(value["context_relation"], str):
        raise ValueError("context_relation must be text.")
    return {
        "visual_summary": value["visual_summary"].strip()[:1200],
        "visual_type": value["visual_type"],
        "visible_text": [item.strip()[:300] for item in value["visible_text"][:30]],
        "concepts": [item.strip()[:200] for item in value["concepts"][:20]],
        "context_relation": value["context_relation"].strip()[:1000],
        "limitations": [item.strip()[:300] for item in value["limitations"][:20]],
    }


def _saved_analysis_is_valid(value: Any) -> bool:
    """Return true only for an already-normalized analysis payload from this schema."""
    try:
        return _json_object_from_response(value) == value
    except (TypeError, ValueError):
        return False



MAX_VISION_IMAGE_DIMENSION = 960
VISION_IMAGE_JPEG_QUALITY = 82
MAX_SOURCE_IMAGE_PIXELS = 40_000_000


def prepare_vision_image(asset_path: Path) -> tuple[bytes, dict[str, Any]]:
    """Create a bounded JPEG for Ollama without changing the source inventory asset.

    Page previews and embedded images may be much larger than the model needs.
    Inference uses a maximum 960-pixel edge and JPEG quality 82; the original
    file and its inventory SHA-256 remain the durable provenance identity.
    """
    try:
        from PIL import Image, ImageOps
    except ImportError as exc:  # pragma: no cover - workflow installs this dependency
        raise RuntimeError(
            "Pillow is required for bounded vision inputs. Install Pillow>=10,<13."
        ) from exc

    with Image.open(asset_path) as source:
        source_width, source_height = source.size
        if (
            not isinstance(source_width, int) or not isinstance(source_height, int)
            or source_width < 1 or source_height < 1
            or source_width * source_height > MAX_SOURCE_IMAGE_PIXELS
        ):
            raise ValueError(
                f"Vision source image dimensions are outside the safe limit: "
                f"{source_width}x{source_height}."
            )
        source.load()
        oriented = ImageOps.exif_transpose(source)
        image = oriented.copy()

    image.thumbnail(
        (MAX_VISION_IMAGE_DIMENSION, MAX_VISION_IMAGE_DIMENSION),
        Image.Resampling.LANCZOS,
    )
    inference_width, inference_height = image.size

    # White is a neutral, predictable background for transparent textbook assets.
    if "A" in image.getbands() or "transparency" in image.info:
        rgba = image.convert("RGBA")
        rgb = Image.new("RGB", rgba.size, (255, 255, 255))
        rgb.paste(rgba, mask=rgba.getchannel("A"))
    else:
        rgb = image.convert("RGB")

    output = io.BytesIO()
    rgb.save(
        output,
        format="JPEG",
        quality=VISION_IMAGE_JPEG_QUALITY,
        optimize=True,
        progressive=False,
    )
    data = output.getvalue()
    if not data:
        raise ValueError("Vision image preprocessing produced an empty JPEG.")

    return data, {
        "profile": "max-edge-960-jpeg-q82-v1",
        "source_width": source_width,
        "source_height": source_height,
        "inference_width": inference_width,
        "inference_height": inference_height,
        "media_type": "image/jpeg",
        "jpeg_quality": VISION_IMAGE_JPEG_QUALITY,
        "byte_count": len(data),
        "sha256": hashlib.sha256(data).hexdigest(),
    }


def analyze_one(
    inventory_dir: Path,
    asset: dict[str, Any],
    *,
    endpoint: str,
    model: str,
    timeout: int | None = None,
    num_ctx: int = 8192,
    num_predict: int = 1024,
    opener=urllib.request.urlopen,
) -> dict[str, Any]:
    relative = asset.get("asset_path")
    if not isinstance(relative, str) or not relative:
        raise ValueError("Asset has no asset_path.")
    asset_path = (inventory_dir / relative).resolve()
    root = inventory_dir.resolve()
    if asset_path != root and root not in asset_path.parents:
        raise ValueError("Asset path escapes the inventory directory.")
    if not asset_path.is_file():
        raise FileNotFoundError(f"Asset file not found: {relative}")
    media_type = str(asset.get("media_type") or mimetypes.guess_type(asset_path.name)[0] or "")
    if media_type not in SUPPORTED_IMAGE_TYPES:
        raise ValueError(f"Unsupported vision media type {media_type!r}; use JPEG, PNG, or WebP assets.")
    expected_hash = asset.get("asset_sha256")
    actual_hash = sha256_file(asset_path)
    if expected_hash and expected_hash != actual_hash:
        raise ValueError("Asset SHA-256 does not match inventory.")
    if not isinstance(asset.get("source_book_id"), str) or not asset["source_book_id"]:
        raise ValueError("Asset is missing source_book_id.")
    page_number = asset.get("source_pdf_page_number")
    if not isinstance(page_number, int) or page_number < 1:
        raise ValueError("Asset is missing a valid source page number.")
    context = str(asset.get("page_text_context") or "")[:1600]
    prompt = (
        "Analyze this textbook visual for an educational content editor. The image may be a full page, "
        "not a cropped figure. Do not guess illegible labels, formulas, quantities, or relationships. "
        "Distinguish visible evidence from uncertainty. Use the supplied page text only as context; "
        "do not claim the image proves something that is not visible. Return only JSON matching the schema. "
        "Keep visible_text short and preserve the original script/language where readable. "
        "Schema: {visual_summary:string, visual_type:diagram|chart|graph|table|map|cartoon|photo|"
        "illustration|equation|page_with_multiple_visuals|other|uncertain, visible_text:string[], "
        "concepts:string[], context_relation:string, limitations:string[]}\n\n"
        f"Book ID: {asset['source_book_id']}\n"
        f"Source PDF page: {page_number}\n"
        f"Asset kind: {asset.get('kind', 'unknown')}\n"
        f"Nearby extracted page text (possibly incomplete):\n{context or '[No extracted text available]'}"
    )
    vision_bytes, vision_input = prepare_vision_image(asset_path)
    payload = {
        "model": model,
        "stream": False,
        "format": ANALYSIS_RESPONSE_SCHEMA,
        "messages": [{
            "role": "user",
            "content": prompt,
            "images": [base64.b64encode(vision_bytes).decode("ascii")],
        }],
        "options": {"temperature": 0, "num_ctx": num_ctx, "num_predict": num_predict},
    }
    base = endpoint.rstrip("/")
    parsed = urllib.parse.urlparse(base)
    if parsed.scheme != "http" or parsed.hostname not in {"localhost", "127.0.0.1", "::1"}:
        raise ValueError("For this first version, the Ollama endpoint must be loopback HTTP (localhost/127.0.0.1/::1).")
    request = urllib.request.Request(
        base + "/api/chat",
        data=json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    try:
        with opener(request, timeout=timeout) as response:
            response_data = json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        # Ollama's response body usually explains malformed/unsupported payloads
        # (for example, image decoding or request-size issues). Keep a bounded
        # diagnostic in the resumable checkpoint instead of only "HTTP Error 400".
        try:
            detail = exc.read(4096).decode("utf-8", errors="replace").strip()
        except Exception:
            detail = ""
        detail = " ".join(detail.split())[:1200]
        message = f"Ollama HTTP {exc.code}"
        if detail:
            message += f": {detail}"
        raise RuntimeError(message) from exc
    if not isinstance(response_data, dict):
        raise ValueError("Ollama returned an invalid response.")
    message = response_data.get("message")
    if not isinstance(message, dict) or not isinstance(message.get("content"), str):
        raise ValueError("Ollama response has no message.content.")
    try:
        parsed_content = json.loads(message["content"])
    except json.JSONDecodeError as exc:
        raise ValueError("Vision model did not return valid JSON.") from exc
    analysis = _json_object_from_response(parsed_content)
    return {
        "asset_id": asset.get("asset_id"),
        "asset_sha256": actual_hash,
        "source_book_id": asset["source_book_id"],
        "source_pdf_sha256": asset.get("source_pdf_sha256"),
        "source_pdf_page_number": page_number,
        "asset_path": relative,
        "asset_kind": asset.get("kind"),
        "page_text_context_sha256": hashlib.sha256(str(asset.get("page_text_context") or "")[:1600].encode("utf-8")).hexdigest(),
        "model_provider": "ollama_local",
        "model": model,
        "analysis_status": "DRAFT_REQUIRES_REVIEW",
        "analysis": analysis,
        "vision_input": vision_input,
        "model_input_preprocessing_version": MODEL_IMAGE_PREPROCESS_VERSION,
        "human_review_required": True,
        "publication_allowed": False,
    }


PROMPT_VERSION = "visual-analysis-prompt-v2"


def run_analysis(
    inventory_path: Path,
    *,
    endpoint: str,
    model: str,
    max_assets: int | None,
    include_page_previews: bool,
    timeout: int | None = None,
    num_ctx: int = 8192,
    num_predict: int = 1024,
    opener=urllib.request.urlopen,
    output_path: Path | None = None,
    resume: bool = False,
    run_id: str | None = None,
    control_repo: Path | None = None,
) -> dict[str, Any]:
    if not 4096 <= num_ctx <= 32768 or not 256 <= num_predict <= 4096:
        raise ValueError("num_ctx must be 4096..32768 and num_predict must be 256..4096.")
    if not inventory_path.is_file():
        raise FileNotFoundError(f"Inventory not found: {inventory_path}")
    inventory = json.loads(inventory_path.read_text(encoding="utf-8"))
    if not isinstance(inventory, dict) or inventory.get("schema_version") != "quantaedge.visual-inventory.v1":
        raise ValueError("Expected a quantaedge.visual-inventory.v1 inventory.")
    source = inventory.get("source")
    assets = inventory.get("assets")
    if not isinstance(source, dict) or not isinstance(assets, list):
        raise ValueError("Visual inventory is missing source or assets.")
    inventory_dir = inventory_path.parent

    # A checkpoint is reusable only for assets that still exist in this exact inventory
    # with the same content hash. Stale rows would otherwise become orphan analyses in
    # Layer 5 and prevent completion after an upstream inventory change.
    current_asset_hashes: dict[str, str] = {}
    current_asset_context_hashes: dict[str, str] = {}
    for asset in assets:
        if not isinstance(asset, dict) or asset.get("kind") not in {"embedded_image", "page_preview"}:
            continue
        if asset.get("kind") == "page_preview" and not include_page_previews:
            continue
        asset_id = asset.get("asset_id")
        if not isinstance(asset_id, str) or not asset_id:
            raise ValueError("An analyzable visual inventory row lacks asset_id; refusing silent omission.")
        if asset_id in current_asset_hashes:
            raise ValueError(f"Duplicate analyzable visual asset_id {asset_id}; refusing silent omission.")
        asset_hash = asset.get("asset_sha256")
        if not isinstance(asset_hash, str) or not asset_hash:
            raise ValueError(f"Analyzable visual asset {asset_id} lacks asset_sha256.")
        current_asset_hashes[asset_id] = asset_hash
        current_asset_context_hashes[asset_id] = hashlib.sha256(str(asset.get("page_text_context") or "")[:1600].encode("utf-8")).hexdigest()

    saved: dict[str, Any] | None = None
    layer_started_at = datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")
    layer_started_clock = time.monotonic()
    previous: dict[str, dict[str, Any]] = {}
    if resume and output_path and output_path.is_file():
        saved = json.loads(output_path.read_text(encoding="utf-8"))
        if not isinstance(saved, dict) or saved.get("schema_version") != "quantaedge.visual-analysis.v1":
            raise ValueError("Cannot resume: existing analysis checkpoint has an unknown schema.")
        if saved.get("source_book_id") != source.get("book_id") or saved.get("source_pdf_sha256") != source.get("pdf_sha256"):
            raise ValueError("Cannot resume: checkpoint source book/PDF hash does not match this inventory.")
        if saved.get("model") != model or saved.get("prompt_version") != PROMPT_VERSION:
            raise ValueError("Cannot resume: model or prompt version changed. Use a new output directory or --overwrite.")
        saved_results = saved.get("results")
        if not isinstance(saved_results, list):
            raise ValueError("Cannot resume: checkpoint results must be a list.")
        seen_saved_ids: set[str] = set()
        for item in saved_results:
            if not isinstance(item, dict) or not item.get("asset_id"):
                continue
            asset_id = str(item["asset_id"])
            if asset_id in seen_saved_ids:
                raise ValueError(f"Cannot resume: checkpoint contains duplicate asset_id {asset_id}.")
            seen_saved_ids.add(asset_id)
            if asset_id not in current_asset_hashes:
                continue
            if item.get("asset_sha256") != current_asset_hashes[asset_id]:
                continue
            if item.get("source_book_id") != source.get("book_id") or item.get("source_pdf_sha256") != source.get("pdf_sha256"):
                continue
            if item.get("model") != model or item.get("prompt_version") != PROMPT_VERSION:
                continue
            previous[asset_id] = item

    selected: list[dict[str, Any]] = []
    seen: set[str] = set()
    skipped_from_checkpoint = 0
    for asset in assets:
        if not isinstance(asset, dict) or asset.get("kind") not in {"embedded_image", "page_preview"}:
            continue
        if asset.get("kind") == "page_preview" and not include_page_previews:
            continue
        asset_id = asset.get("asset_id")
        if not isinstance(asset_id, str) or not asset_id:
            raise ValueError("An analyzable visual inventory row lacks asset_id; refusing silent omission.")
        if asset_id in seen:
            raise ValueError(f"Duplicate analyzable visual asset_id {asset_id}; refusing silent omission.")
        seen.add(asset_id)
        existing = previous.get(str(asset_id), {})
        if (
            existing.get("analysis_status") in {"ANALYSIS_ERROR", "ANALYSIS_ERROR_TERMINAL"}
            and existing.get("model_input_preprocessing_version") != MODEL_IMAGE_PREPROCESS_VERSION
        ):
            # A safer preprocessing profile grants failed legacy assets one fresh
            # bounded retry budget; successful old analyses remain reusable.
            existing = dict(existing)
            existing["attempt_count"] = 0
            existing["analysis_status"] = "ANALYSIS_ERROR"
            existing["run_id"] = None
            existing["model_input_preprocessing_version"] = MODEL_IMAGE_PREPROCESS_VERSION
            existing["error"] = ("Retrying after a vision preprocessing upgrade. " + str(existing.get("error") or ""))[:1200]
            previous[str(asset_id)] = existing
        if (
            existing.get("analysis_status") == "ANALYSIS_ERROR_TERMINAL"
            and existing.get("model_input_preprocessing_version") == MODEL_IMAGE_PREPROCESS_VERSION
        ):
            continue
        if (
            existing.get("analysis_status") == "ANALYSIS_ERROR"
            and int(existing.get("attempt_count", 0) or 0) >= MAX_ASSET_ANALYSIS_ATTEMPTS
        ):
            existing = dict(existing)
            existing["analysis_status"] = "ANALYSIS_ERROR_TERMINAL"
            existing["human_review_required"] = True
            existing["publication_allowed"] = False
            previous[str(asset_id)] = existing
            continue
        if (
            existing.get("analysis_status") == "DRAFT_REQUIRES_REVIEW"
            and _saved_analysis_is_valid(existing.get("analysis"))
            and existing.get("asset_sha256") == asset.get("asset_sha256")
            and existing.get("model") == model
            and existing.get("prompt_version") == PROMPT_VERSION
            and existing.get("page_text_context_sha256")
                == hashlib.sha256(str(asset.get("page_text_context") or "")[:1600].encode("utf-8")).hexdigest()
        ):
            skipped_from_checkpoint += 1
            continue
        # Within a single GitHub run, don't retry a failed asset in every batch.
        # A later workflow run has a different run_id and will retry it.
        if run_id and existing.get("analysis_status") == "ANALYSIS_ERROR" and existing.get("run_id") == run_id:
            continue
        if max_assets is None or len(selected) < max_assets:
            selected.append(asset)

    results_by_id = dict(previous)
    processed_this_run = 0
    processed_asset_ids: list[str] = []
    operator_yield: dict[str, str] | None = None

    def checkpoint() -> dict[str, Any]:
        ordered_results = list(results_by_id.values())
        analyzed_count = 0
        failed_count = 0
        retryable_failure_count = 0
        terminal_failure_count = 0
        for asset_id, asset_hash in current_asset_hashes.items():
            item = results_by_id.get(asset_id)
            if not isinstance(item, dict):
                continue
            if (
                item.get("asset_sha256") != asset_hash
                or item.get("source_book_id") != source.get("book_id")
                or str(item.get("source_pdf_sha256") or "").lower()
                    != str(source.get("pdf_sha256") or "").lower()
                or item.get("model") != model
                or item.get("prompt_version") != PROMPT_VERSION
            ):
                continue
            if item.get("analysis_status") in {"ANALYSIS_ERROR", "ANALYSIS_ERROR_TERMINAL"}:
                failed_count += 1
                if item.get("analysis_status") == "ANALYSIS_ERROR_TERMINAL":
                    terminal_failure_count += 1
                else:
                    retryable_failure_count += 1
                continue
            if (
                item.get("analysis_status") == "DRAFT_REQUIRES_REVIEW"
                and item.get("page_text_context_sha256") == current_asset_context_hashes[asset_id]
                and _saved_analysis_is_valid(item.get("analysis"))
            ):
                analyzed_count += 1
        remaining_count = max(0, len(seen) - analyzed_count)
        duration_samples = [
            float(item["duration_seconds"]) for item in ordered_results
            if isinstance(item, dict) and item.get("model") == model
            and item.get("prompt_version") == PROMPT_VERSION
            and item.get("analysis_status") == "DRAFT_REQUIRES_REVIEW"
            and _saved_analysis_is_valid(item.get("analysis"))
            and isinstance(item.get("duration_seconds"), (int, float))
            and not isinstance(item.get("duration_seconds"), bool) and item["duration_seconds"] > 0
        ]
        model_runtime_samples = [
            float(item["duration_seconds"]) for item in ordered_results
            if isinstance(item, dict) and item.get("model") == model
            and item.get("prompt_version") == PROMPT_VERSION
            and item.get("analysis_status") in {"DRAFT_REQUIRES_REVIEW", "ANALYSIS_ERROR", "ANALYSIS_ERROR_TERMINAL"}
            and isinstance(item.get("duration_seconds"), (int, float))
            and not isinstance(item.get("duration_seconds"), bool) and item["duration_seconds"] > 0
        ]
        sorted_durations = sorted(duration_samples)
        middle = len(sorted_durations) // 2
        median_duration = (
            sorted_durations[middle] if len(sorted_durations) % 2
            else (sorted_durations[middle - 1] + sorted_durations[middle]) / 2
        ) if sorted_durations else None
        now_utc = datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")
        results_changed = saved is None or saved.get("results") != ordered_results
        summary = {
            "duration_sample_count": len(duration_samples),
            "total_model_seconds_recorded": round(sum(model_runtime_samples), 1),
            "median_asset_duration_seconds": round(median_duration, 1) if median_duration is not None else None,
            "estimated_model_seconds_remaining": round(remaining_count * median_duration, 1) if median_duration is not None and len(duration_samples) >= 5 else None,
            "elapsed_seconds_this_attempt": round(time.monotonic() - layer_started_clock, 1),
            "assets_selected": len(selected) + skipped_from_checkpoint,
            "assets_processed_this_run": processed_this_run,
            "assets_processed_ids": list(processed_asset_ids),
            "assets_eligible": len(seen),
            "assets_analyzed": analyzed_count,
            "assets_remaining": remaining_count,
            "assets_completion_percent": round(100 * analyzed_count / len(seen), 1) if seen else 0.0,
            "assets_failed": failed_count,
            "assets_retryable_failures": retryable_failure_count,
            "assets_terminal_failures": terminal_failure_count,
            "operator_yield_requested": operator_yield is not None,
            "operator_control_status": (operator_yield or {}).get("status"),
            "operator_control_reason": (operator_yield or {}).get("reason"),
            "assets_skipped_from_checkpoint": skipped_from_checkpoint,
            "batch_limit": max_assets,
            "publication_allowed": False,
        }
        result = {
            "schema_version": "quantaedge.visual-analysis.v1",
            "created_at": (saved or {}).get("created_at") or layer_started_at,
            "started_at": (saved or {}).get("started_at") or layer_started_at,
            "attempt_started_at": layer_started_at,
            "updated_at": now_utc,
            "last_progress_at": now_utc if results_changed else ((saved or {}).get("last_progress_at") or (saved or {}).get("created_at") or layer_started_at),
            "completed_at": ((saved or {}).get("completed_at") or now_utc) if seen and remaining_count == 0 and failed_count == 0 else None,
            "layer_status": "COMPLETE" if seen and remaining_count == 0 and failed_count == 0 else ("CHECKPOINTED" if processed_this_run or skipped_from_checkpoint else "IN_PROGRESS"),
            "estimated_model_seconds_remaining": summary["estimated_model_seconds_remaining"],
            "analysis_status": "DRAFT_VISION_ANALYSIS_ONLY",
            "source_inventory": inventory_path.name,
            "source_book_id": source.get("book_id"),
            "source_pdf_sha256": source.get("pdf_sha256"),
            "model_provider": "ollama_local",
            "model": model,
            "prompt_version": PROMPT_VERSION,
            "model_input_preprocessing_version": MODEL_IMAGE_PREPROCESS_VERSION,
            "summary": summary,
            "results": ordered_results,
        }
        if output_path:
            output_path.parent.mkdir(parents=True, exist_ok=True)
            temporary = output_path.with_suffix(output_path.suffix + ".tmp")
            temporary.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
            temporary.replace(output_path)
        return result

    # Persist the initial state and every result, so runner interruption loses at most
    # the currently executing asset. Successful assets are reused only when their
    # content hash, model tag and prompt version still match; errors are retried.
    result = checkpoint()
    print(
        f"[visual-analysis] READY book={source.get('book_id')} model={model} "
        f"eligible_visuals={len(seen)} existing_results={len(previous)} "
        f"already_analyzed={skipped_from_checkpoint} selected_this_batch={len(selected)} "
        f"batch_limit={max_assets if max_assets is not None else 'all'} "
        f"run_id={run_id or 'local'}",
        flush=True,
    )
    total_eligible = result["summary"]["assets_eligible"]
    print(
        f"[progress] {source.get('book_id')}: "
        f"{result['summary']['assets_analyzed']:,}/{total_eligible:,} analyzed "
        f"({result['summary']['assets_completion_percent']:.1f}%) | "
        f"remaining: {result['summary']['assets_remaining']:,} | "
        f"failures recorded: {result['summary']['assets_failed']:,} | "
        f"this pass: 0/{len(selected)} | "
        + (
            f"estimated passes remaining: {math.ceil(result['summary']['assets_remaining'] / max_assets):,} "
            f"at {max_assets} visuals/pass"
            if max_assets else "all remaining visuals in one pass"
        ),
        flush=True,
    )
    print(
        "[resources] Scope: this GitHub Actions runner only; parallel workflows run on separate runners.",
        flush=True,
    )
    print(format_resource_status(), flush=True)
    if not selected:
        print(f"[visual-analysis] NO_PENDING_ASSETS book={source.get('book_id')} run_id={run_id or 'local'}", flush=True)
    for asset_index, asset in enumerate(selected, start=1):
        asset_id = str(asset["asset_id"])
        existing = results_by_id.get(asset_id, {})
        asset_started_at = datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")
        asset_started_clock = time.monotonic()
        print(
            f"[visual-analysis] START {asset_index}/{len(selected)} asset_id={asset_id} "
            f"page={asset.get('source_pdf_page_number')} kind={asset.get('kind')} "
            f"run_id={run_id or 'local'}",
            flush=True,
        )
        print(format_resource_status(), flush=True)
        # The selection pass above is authoritative: it already rejects reusable
        # checkpoints whose asset hash, source, model, prompt or page-text context
        # differs. Do not perform a weaker second check here, or stale successful
        # analyses can be skipped after the page context changed.
        # The inventory-level source identity is authoritative: the pipeline verified it
        # against the exact selected whole-book PDF before analysis. Legacy asset rows with
        # stale source fields must not create success records that can never be reused.
        analysis_asset = dict(asset)
        expected_book_id = source.get("book_id")
        expected_pdf_sha256 = source.get("pdf_sha256")
        if (analysis_asset.get("source_book_id") != expected_book_id
                or str(analysis_asset.get("source_pdf_sha256") or "").lower()
                != str(expected_pdf_sha256 or "").lower()):
            print(
                f"[visual-analysis] SOURCE_IDENTITY_NORMALIZED asset_id={asset_id} "
                "using validated inventory-level book/PDF identity",
                flush=True,
            )
        analysis_asset["source_book_id"] = expected_book_id
        analysis_asset["source_pdf_sha256"] = expected_pdf_sha256
        try:
            item = analyze_one(inventory_dir, analysis_asset, endpoint=endpoint, model=model, timeout=timeout, num_ctx=num_ctx, num_predict=num_predict, opener=opener)
            # Bind all checkpoint fingerprints to the exact inventory row that was
            # selected above. This prevents a successful model response from being
            # repeatedly re-selected when a legacy/canonicalized row carries stale
            # metadata despite the same exact asset bytes and source-bound inventory.
            item["asset_id"] = asset_id
            item["asset_sha256"] = current_asset_hashes[asset_id]
            item["source_book_id"] = source.get("book_id")
            item["source_pdf_sha256"] = source.get("pdf_sha256")
            item["model"] = model
            item["prompt_version"] = PROMPT_VERSION
            item["page_text_context_sha256"] = current_asset_context_hashes[asset_id]
            if run_id:
                item["run_id"] = run_id
            item["started_at"] = asset_started_at
            item["completed_at"] = datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")
            item["duration_seconds"] = round(time.monotonic() - asset_started_clock, 3)
            item["checkpointed_at"] = item["completed_at"]
            results_by_id[asset_id] = item
            print(
                f"[visual-analysis] RESULT asset_id={asset_id} status={item.get('analysis_status')} "
                f"duration_seconds={item['duration_seconds']:.1f}",
                flush=True,
            )
        except Exception as exc:
            error_text = " ".join(str(exc).split())[:180]
            results_by_id[asset_id] = {
                "asset_id": asset.get("asset_id"),
                "asset_sha256": asset.get("asset_sha256"),
                "page_text_context_sha256": current_asset_context_hashes[asset_id],
                "source_book_id": source.get("book_id"),
                "source_pdf_sha256": source.get("pdf_sha256"),
                "source_pdf_page_number": asset.get("source_pdf_page_number"),
                "asset_path": asset.get("asset_path"),
                "model_provider": "ollama_local",
                "model": model,
                "prompt_version": PROMPT_VERSION,
                "model_input_preprocessing_version": MODEL_IMAGE_PREPROCESS_VERSION,
                "attempt_count": int(existing.get("attempt_count", 0) or 0) + 1,
                "run_id": run_id,
                "started_at": asset_started_at,
                "completed_at": datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z"),
                "duration_seconds": round(time.monotonic() - asset_started_clock, 3),
                "analysis_status": "ANALYSIS_ERROR",
                "error": str(exc)[:500],
                "human_review_required": True,
                "publication_allowed": False,
            }
            attempt_count = int(results_by_id[asset_id].get("attempt_count", 0) or 0)
            if attempt_count >= MAX_ASSET_ANALYSIS_ATTEMPTS:
                results_by_id[asset_id]["analysis_status"] = "ANALYSIS_ERROR_TERMINAL"
            results_by_id[asset_id]["human_review_required"] = True
            results_by_id[asset_id]["publication_allowed"] = False
            print(
                f"[visual-analysis] RESULT asset_id={asset_id} status={results_by_id[asset_id].get('analysis_status')} "
                f"attempt={attempt_count}/{MAX_ASSET_ANALYSIS_ATTEMPTS} duration_seconds={results_by_id[asset_id]['duration_seconds']:.1f} error={error_text}",
                flush=True,
            )
        processed_this_run += 1
        processed_asset_ids.append(asset_id)
        result = checkpoint()
        print(
            f"[visual-analysis] CHECKPOINT saved processed_this_batch={processed_this_run}/{len(selected)} "
            f"analyzed_total={result['summary']['assets_analyzed']} "
            f"failed_total={result['summary']['assets_failed']}",
            flush=True,
        )

    # Poll only after the bounded analysis batch. Each asset has already been
    # written to the local atomic checkpoint; the outer pipeline commits this
    # batch and its Layer 5 ledger before yielding.
    if control_repo is not None:
        try:
            from scripts.textbook_operations_control import poll_control
            decision = poll_control(control_repo.resolve(), "layers_1_5")
            if not decision["continue"]:
                operator_yield = {
                    "status": str(decision["status"]),
                    "reason": str(decision.get("reason") or "Operator requested a safe yield."),
                }
        except Exception as exc:
            operator_yield = {
                "status": "CONTROL_UNAVAILABLE",
                "reason": f"Global operations lock could not be read; fail-closed yield: {exc}",
            }
    result = checkpoint()
    print(
        f"[progress] {source.get('book_id')}: "
        f"{result['summary']['assets_analyzed']:,}/{total_eligible:,} analyzed "
        f"({result['summary']['assets_completion_percent']:.1f}%) | "
        f"remaining: {result['summary']['assets_remaining']:,} | "
        f"failures recorded: {result['summary']['assets_failed']:,} | "
        f"this pass: {processed_this_run}/{len(selected)}"
        + (
            f" | estimated passes remaining: {math.ceil(result['summary']['assets_remaining'] / max_assets):,} "
            f"at {max_assets} visuals/pass" if max_assets else ""
        ),
        flush=True,
    )
    if operator_yield:
        print(
            f"[visual-analysis] OPERATOR_YIELD status={operator_yield['status']} "
            f"reason={operator_yield['reason']}",
            flush=True,
        )
        print(
            f"[progress] {source.get('book_id')}: "
            f"{result['summary']['assets_analyzed']:,}/{total_eligible:,} analyzed "
            f"({result['summary']['assets_completion_percent']:.1f}%) | "
            f"remaining: {result['summary']['assets_remaining']:,} | "
            f"failures recorded: {result['summary']['assets_failed']:,} | "
            f"this pass: {processed_this_run}/{len(selected)}"
            + (
                f" | estimated passes remaining: {math.ceil(result['summary']['assets_remaining'] / max_assets):,} "
                f"at {max_assets} visuals/pass"
                if max_assets else ""
            ),
            flush=True,
        )
        print(format_resource_status(), flush=True)
    print(
        f"[visual-analysis] BATCH_COMPLETE book={source.get('book_id')} "
        f"processed_this_batch={processed_this_run} selected_this_batch={len(selected)} "
        f"analyzed_total={result['summary']['assets_analyzed']} failed_total={result['summary']['assets_failed']} "
        f"remaining={result['summary']['assets_remaining']} "
        f"completion={result['summary']['assets_completion_percent']:.1f}%",
        flush=True,
    )
    return result

def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--inventory", required=True, type=Path, help="Path to visual-inventory.v1.json.")
    parser.add_argument("--model", required=True, help="An already-installed Ollama vision model tag.")
    parser.add_argument("--endpoint", default="http://127.0.0.1:11434", help="Local Ollama endpoint.")
    parser.add_argument("--max-assets", type=int, help="Optional per-invocation batch size; omit it to process every remaining eligible visual. Never limits total assets.")
    parser.add_argument("--include-page-previews", action="store_true", help="Include full-page previews; these may cost more context.")
    parser.add_argument("--timeout", type=int, default=0, help="HTTP request timeout in seconds; 0 waits for the model response without a per-request timeout.")
    parser.add_argument("--num-ctx", type=int, default=8192, help="Ollama context size; 8192 avoids prior 4096-token input failures.")
    parser.add_argument("--num-predict", type=int, default=1024, help="Bounded output-token budget for visual JSON.")
    parser.add_argument("--output", type=Path, help="Optional checkpoint path; use a model-specific path to preserve checkpoints across model comparisons.")
    parser.add_argument("--resume", action="store_true", help="Resume from the existing output checkpoint and retry failed assets.")
    parser.add_argument("--run-id", help="Optional runner-run identifier; failed assets are not retried repeatedly within that run.")
    parser.add_argument("--control-repo", type=Path, help="Enable global operations-control polling at the end of each bounded batch.")
    parser.add_argument("--overwrite", action="store_true", help="Discard an existing checkpoint and start a fresh analysis.")
    args = parser.parse_args()
    output_path = args.output or (args.inventory.parent / "visual-analysis.v1.json")
    try:
        if args.max_assets is not None and args.max_assets < 1:
            raise ValueError("--max-assets, when supplied as a per-invocation batch size, must be positive.")
        if args.timeout != 0 and (args.timeout < 10 or args.timeout > 900):
            raise ValueError("--timeout must be 0 (no per-request timeout) or between 10 and 900 seconds.")
        if output_path.exists() and not (args.resume or args.overwrite):
            raise FileExistsError(f"Refusing to overwrite {output_path}; pass --resume to continue or --overwrite to restart.")
        if args.resume and args.overwrite:
            raise ValueError("Choose only one of --resume or --overwrite.")
        if args.overwrite:
            output_path.unlink(missing_ok=True)
        result = run_analysis(
            args.inventory, endpoint=args.endpoint, model=args.model,
            max_assets=args.max_assets, include_page_previews=args.include_page_previews,
            timeout=None if args.timeout == 0 else args.timeout, num_ctx=args.num_ctx, num_predict=args.num_predict,
            output_path=output_path, resume=args.resume, run_id=args.run_id,
            control_repo=args.control_repo,
        )
    except (OSError, ValueError, RuntimeError, json.JSONDecodeError) as exc:
        print(f"Visual analysis stopped safely: {exc}", file=sys.stderr)
        return 2
    print(json.dumps({"output": str(output_path), **result["summary"], "model": args.model}, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
