#!/usr/bin/env python3
"""Plan source-bound Layers 6–8 generation jobs for all selected whole-book editions."""
from __future__ import annotations

import argparse
import json
import os
import sys
from pathlib import Path
from typing import Any

# Direct execution sets sys.path[0] to scripts/, not the repository root.
REPO_ROOT = Path(__file__).resolve().parents[1]
if str(REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(REPO_ROOT))

from scripts.plan_textbook_layer45_matrix import BOOKS


def plan_sources(class_scope: str = "all", source_book_id: str = "all") -> list[dict[str, Any]]:
    scope = str(class_scope).strip().lower()
    if scope not in {"all", "6", "7", "8"}:
        raise ValueError("class scope must be all, 6, 7 or 8")
    selected = [dict(item) for item in BOOKS if scope == "all" or str(item["class_no"]) == scope]
    requested_book = str(source_book_id or "all").strip()
    if requested_book != "all":
        match = next((item for item in selected if item["book_id"] == requested_book), None)
        if match is None:
            raise ValueError(
                f"source_book_id {requested_book!r} is not part of the selected class scope {scope!r}."
            )
        selected = [match]
    rows = [
        {
            "class_no": str(item["class_no"]),
            "book_id": item["book_id"],
            "book_slug": item["book_slug"],
        }
        for item in selected
    ]
    if not rows:
        raise ValueError(f"No canonical source books found for class scope {scope!r}.")
    ids = [row["book_id"] for row in rows]
    if len(ids) != len(set(ids)):
        raise ValueError("Canonical whole-book source IDs are not unique.")
    expected = {"6": 4, "7": 6, "8": 6}
    if scope == "all":
        for grade, count in expected.items():
            actual = sum(str(row["class_no"]) == grade for row in rows)
            if actual != count:
                raise ValueError(f"Class {grade} source registry mismatch: expected {count}, found {actual}.")
        if len(rows) != 16:
            raise ValueError(f"All-class source registry must contain 16 books, found {len(rows)}.")
    return rows


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--class-no", default="all", choices=("all", "6", "7", "8"))
    parser.add_argument("--source-book-id", default="all")
    parser.add_argument("--github-output", type=Path, default=Path(os.environ["GITHUB_OUTPUT"]) if os.environ.get("GITHUB_OUTPUT") else None)
    args = parser.parse_args(argv)
    try:
        rows = plan_sources(args.class_no, args.source_book_id)
        payload = json.dumps({"include": rows}, ensure_ascii=False, separators=(",", ":"))
        if args.github_output:
            with args.github_output.open("a", encoding="utf-8") as handle:
                handle.write(f"matrix={payload}\n")
        print(payload)
        return 0
    except (OSError, ValueError) as exc:
        print(f"Layers 6–8 source matrix rejected: {exc}", file=__import__("sys").stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
