"""Pair measured runs by pack, experiment and cache scenario. Reads JSON Lines, never launches Minecraft."""

import argparse
import collections
import json
import math
import re
from pathlib import Path
from statistics import median
import sys

SCENARIOS = {"cold", "hit", "reconnect", "reload"}
IDENTITY = ("pack", "experiment", "scenario", "loader", "jei", "jdk", "environment", "workload", "probe",
            "common_flags", "page_cache")
BASE = ("sidebar_ms", "correct_search_ms", "focus_transfer_ms", "callbacks_ms", "dynamic_search_ms",
        "game_to_usable_ms", "first_search_ms", "first_focus_ms", "longest_frame_ms", "frames_over_50",
        "excess_ms", "process_cpu_ms", "allocated_bytes", "live_heap_bytes")
BACKEND = ("library_load_ms", "bridge_ms", "pack_ms", "cold_build_ms", "page_faults", "read_verify_ms",
           "rebind_ms", "invalid_rebuild_ms", "write_ms", "native_peak_bytes", "working_set_bytes")
GATES = ("aa_stable", "equivalent", "path_confirmed", "fallback_verified")
NATIVE_GATES = ("java_stable", "replaceable_cpu_observed", "same_algorithm")
DIAGNOSTIC = re.compile(r"(?<!\w)(?:-D)?jet\.benchmark\.(?:detail|traceStages|traceIron|verifyJobTools)=(?i:true)\b")


def template():
    return {**dict.fromkeys(IDENTITY, ""), "run": "", "side": "A", "pair": 1, "position": 1,
            "jar_sha256": "", "variable": "", "evidence": "", "mode": "timing",
            **dict.fromkeys(GATES + NATIVE_GATES), "metrics": dict.fromkeys(BASE + BACKEND)}


def groups(path):
    records = collections.defaultdict(list)
    seen = set()
    with path.open("r", encoding="utf-8-sig") as stream:
        for number, line in enumerate(stream, 1):
            if not line.strip():
                continue
            run = json.loads(line)
            if not isinstance(run, dict) or any(not str(run.get(k) or "").strip()
                                               for k in IDENTITY + ("run", "variable", "evidence", "jar_sha256")):
                raise ValueError(f"row {number} missing run identity")
            if run["run"] in seen:
                raise ValueError(f"row {number} duplicates run ID")
            seen.add(run["run"])
            if run.get("mode") != "timing" or any(DIAGNOSTIC.search(str(run[key]))
                                                  for key in ("common_flags", "variable", "probe")):
                raise ValueError(f"row {number} diagnostic data cannot enter a timing comparison")
            if run.get("side") not in ("A", "B") or type(run.get("position")) is not int or run["position"] not in (1, 2):
                raise ValueError(f"row {number} needs side A/B and pair position 1/2")
            if type(run.get("pair")) is not int or run["pair"] <= 0 or run["scenario"] not in SCENARIOS:
                raise ValueError(f"row {number} invalid pair or scenario")
            sha = run["jar_sha256"]
            if len(sha) != 64 or any(c not in "0123456789abcdefABCDEF" for c in sha):
                raise ValueError(f"row {number} invalid SHA-256")
            if not isinstance(run.get("metrics"), dict):
                raise ValueError(f"row {number} missing measurements")
            for key, value in run["metrics"].items():
                if value is not None and (type(value) not in (int, float) or not math.isfinite(value) or value < 0):
                    raise ValueError(f"row {number} invalid {key}, use null for unknown")
            records[run["pack"], run["experiment"], run["scenario"]].append(run)
    if not records:
        raise ValueError("no timing records")
    return records


def report(runs, native, batch):
    by_pair = collections.defaultdict(dict)
    by_side = collections.defaultdict(set)
    reasons = set()
    checks = GATES + (NATIVE_GATES if native else ())
    for field in IDENTITY:
        if any(r[field] != runs[0][field] for r in runs):
            raise ValueError(f"uncontrolled change to {field} in {runs[0]['experiment']}")
    for run in runs:
        pair, side = by_pair[run["pair"]], run["side"]
        if side in pair:
            raise ValueError(f"duplicate side {side} for pair {run['pair']}")
        pair[side] = run
        by_side[side].add((run["jar_sha256"].lower(), run["variable"]))
        reasons.update(k for k in checks if run.get(k) is not True)
    if any(len(settings) != 1 for settings in by_side.values()):
        raise ValueError("JAR or experimental variable changed within a side")
    metrics = BASE + (BACKEND if native else ())
    results = {k: [] for k in metrics}
    order = []
    for index, pair in sorted(by_pair.items()):
        if set(pair) != {"A", "B"}:
            reasons.add(f"incomplete pair {index}")
            continue
        a, b = pair["A"], pair["B"]
        if a["position"] == b["position"]:
            raise ValueError(f"pair {index} ambiguous order")
        if not batch and a["jar_sha256"].lower() != b["jar_sha256"].lower():
            raise ValueError("single-switch comparison changed JAR, use --batch for whole builds")
        if (a["variable"], a["jar_sha256"].lower()) == (b["variable"], b["jar_sha256"].lower()):
            reasons.add("no experimental difference")
        order.append("AB" if a["position"] == 1 else "BA")
        for metric in metrics:
            x, y = a["metrics"].get(metric), b["metrics"].get(metric)
            if x is None or y is None:
                reasons.add(f"missing {metric}")
                continue
            results[metric].append([index, x, y, y - x])
    if len(order) < 3 or any(x == y for x, y in zip(order, order[1:])):
        reasons.add("need at least three alternating pairs")
    summary = {}
    for metric, values in results.items():
        if not values:
            summary[metric] = None
            continue
        _, control, candidate, deltas = zip(*values)
        noise = max(control) - min(control)
        d = median(deltas)
        summary[metric] = {"pairs_index_a_b_delta": values, "median_a": median(control), "median_b": median(candidate),
                           "median_delta_b_minus_a": d, "control_range": noise,
                           "observation_only": len(values) < 3 or abs(d) <= noise or bool(reasons)}
    if not reasons and all(item["observation_only"] for item in summary.values()):
        reasons.add("all deltas within control variation")
    if native:
        net = summary["game_to_usable_ms"]
        if not net or net["median_delta_b_minus_a"] >= 0 or net["observation_only"]:
            reasons.add("no repeatable end-to-end gain established")
    return {"order": order, "open_checks": sorted(reasons), "metrics": summary,
            "decision": "observation only" if reasons else "eligible for review, inspect first-action and frame regressions",
            "runs": [{"id": r["run"], "side": r["side"], "evidence": r["evidence"]} for r in runs]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("file", nargs="?", type=Path)
    parser.add_argument("--template", action="store_true")
    parser.add_argument("--native", action="store_true", help="include the conditional Java/native feasibility criteria")
    parser.add_argument("--batch", action="store_true", help="compare two complete builds")
    args = parser.parse_args()
    if args.template:
        print(json.dumps(template()))
        return
    if not args.file:
        parser.error("provide JSON Lines or --template")
    observed = groups(args.file)
    for (pack, experiment, scenario), records in observed.items():
        data = report(records, args.native, args.batch)
        data.update(pack=pack, experiment=experiment, scenario=scenario)
        data["other_scenarios_missing"] = sorted(SCENARIOS - {s for p, x, s in observed if (p, x) == (pack, experiment)})
        if args.native and data["other_scenarios_missing"]:
            data["decision"] = "observation only, missing cache scenarios"
        print(json.dumps(data, ensure_ascii=False))


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, TypeError) as exc:
        sys.exit(str(exc))
