"""Compare JET traceStages files offline. No game launch, network access or file writes."""

import argparse
import collections
import hashlib
import itertools
import json
import pathlib
import sys


# Logical dependency order, not wall-clock order. Within a stage keep actual encounter order.
GROUPS = {
    "environment": "settings",
    "focus-stack": "focus-pass focus",
    "plugins": "plugin plugin-result",
    "stations": "station",
    "registration": "batch input",
    "supplier": "slot options link",
    "typed-roles": "role",
    "postings": "write",
    "acceptance": "accept",
    "focus-lookup": ("legacy-get legacy-get-entry exact-get exact-get-entry "
                     "grouped-get grouped-get-entry"),
    "initial-visibility": "initial-visibility",
    "visibility-edits": "visibility-edit",
    "category-decisions": "category-decision",
    "category-order": "category-list category-entry",
    "visible-recipes": "result result-entry focus-total",
    "catalog-order": "catalog",
    "ordered-stacks": "stack",
    "search": "query",
}
GROUP = {name: group for group, names in GROUPS.items() for name in names.split()}
SCOPES = {
    "recipes": tuple(GROUPS),
    "projection": ("environment", "category-decisions", "category-order"),
    "category": ("environment", "category-decisions", "category-order", "focus-stack",
                 "visible-recipes", "ordered-stacks", "search"),
    "order": ("environment", "focus-stack", "initial-visibility", "visible-recipes", "catalog-order", "ordered-stacks", "search"),
}


def rows(path):
    with path.open("rb") as stream:
        for number, line in enumerate(stream, 1):
            if not line.endswith(b"\n"):
                raise ValueError(f"{path.name} has a truncated row at {number}")
            yield number, line


class Coverage:
    """Validate the counts inside a single run even when both traces have identical gaps."""

    def __init__(self):
        self.category_entries = 0
        self.decisions = 0
        self.category_passes = []
        self.focus = None
        self.visible = 0
        self.lookup = None
        self.expected = self.seen = 0

    def observe(self, stage, fields, number):
        if stage == "category-decision":
            if len(fields) != 3 or not fields[1] or fields[2] not in ("true", "false"):
                raise ValueError(f"malformed category decision at {number}")
            self.decisions += 1
        elif stage == "category-list":
            if self.category_entries or len(fields) != 2 or int(fields[1]) < 0:
                raise ValueError(f"inconsistent category count at {number}")
            self.category_entries = int(fields[1])
            self.category_passes.append({"decisions": self.decisions, "entries": self.category_entries})
            self.decisions = 0
        elif stage == "category-entry":
            if not self.category_entries or len(fields) != 2 or not fields[1]:
                raise ValueError(f"unexpected category at {number}")
            self.category_entries -= 1
        elif stage == "focus":
            if self.focus is not None or len(fields) != 4:
                raise ValueError(f"unbalanced focus at {number}")
            self.focus = fields[1:3]
            self.visible = 0
        elif stage == "focus-total":
            if self.lookup or self.focus != fields[1:3] or len(fields) != 5 or self.visible != int(fields[3]):
                raise ValueError(f"focus result subtotal mismatch at {number}")
            self.focus = None
        elif stage == "focus-pass":
            if self.focus is not None:
                raise ValueError(f"unterminated focus at {number}")
        elif stage.endswith("-entry"):
            key = (stage.removesuffix("-entry"), fields[1:4])
            if len(fields) != 6 or key != self.lookup or int(fields[4]) != self.seen:
                raise ValueError(f"inconsistent {stage} at {number}")
            self.seen += 1
            if self.seen == self.expected:
                self.lookup = None
        else:
            if self.lookup or self.focus != fields[1:3] or len(fields) != 6 or int(fields[5]) < 0:
                raise ValueError(f"missing or misplaced lookup entries at {number}")
            self.seen, self.expected = 0, int(fields[5])
            if self.expected:
                self.lookup = (stage, fields[1:4])
            if stage == "result":
                self.visible += self.expected

    def complete(self):
        return self.focus is None and self.lookup is None and self.category_entries == 0 and self.decisions == 0


def stack_differences(path, changed):
    """Bounded-memory second pass, only for queries with different ordered stack rows."""
    def entries(label):
        prefix = b"stack\t" + label + b"/"
        for number, line in rows(path):
            if line.startswith(prefix):
                fields = line.rstrip(b"\r\n").split(b"\t")
                index = int(fields[1].partition(b"/")[2])
                if index in changed:
                    yield index, int(fields[2]), number, fields[3:]

    # The query sequence may be immediate or warmed up. Compare by query and ordinal,
    # never align a dropped final stack with the beginning of the next query.
    def groups(label):
        return itertools.groupby(entries(label), key=lambda row: row[0])

    result = {index: {"changed_ordinals": 0, "examples": []} for index in changed}
    left, right = groups(b"first"), groups(b"last")
    a, b = next(left, None), next(right, None)
    order = {index: n for n, index in enumerate(changed)}
    while a or b:
        index = min((item[0] for item in (a, b) if item), key=order.get)
        first = a[1] if a and a[0] == index else ()
        last = b[1] if b and b[0] == index else ()
        for x, y in itertools.zip_longest(first, last):
            if x and y and x[3] == y[3]:
                continue
            delta = result[index]
            delta["changed_ordinals"] += 1
            if len(delta["examples"]) >= 10:
                continue
            fields = ["item_and_count", "stack_hash", "uid_group"]
            changes = [key for key, u, v in zip(fields, x[3], y[3]) if u != v] if x and y else ["missing"]
            delta["examples"].append({"ordinal": (x or y)[1], "changed": changes,
                                      "first_item": x[3][0].decode() if x else None,
                                      "last_item": y[3][0].decode() if y else None,
                                      "first_line": x[2] if x else None, "last_line": y[2] if y else None})
        if a and a[0] == index:
            a = next(left, None)
        if b and b[0] == index:
            b = next(right, None)
    return result


def scan(path, scope, require_all_stacks=False):
    hashes = {g: hashlib.sha256() for g in SCOPES[scope]}
    count = collections.Counter()
    unresolved = collections.Counter()
    focus = set()
    stack = set()
    queries = {"first": {}, "last": {}}
    catalog = {"first": {}, "last": {}}
    focus_pass = None
    coverage = Coverage()
    visible = {key: hashlib.sha256() for key in queries}
    stack_order = collections.defaultdict(hashlib.sha256)
    stack_count = collections.Counter()
    settings = None
    query_changes = {}
    changed_stacks = []
    outside_scope = []
    projection = scope == "projection"
    ended = False
    generation = None
    errors = []
    attempts = batch_total = -1
    by_category = collections.Counter()
    next_input = 1
    for number, line in rows(path):
        if ended:
            raise ValueError(f"{path.name} has data after its footer")
        fields = line.rstrip(b"\r\n").decode("utf-8").split("\t")
        stage = fields[0]
        count[stage] += 1
        if number == 1:
            if fields[:2] != ["format", "1"] or len(fields) != 3:
                raise ValueError(f"{path.name} has no recognized JET trace header")
            generation = int(fields[2])
            batch_total = 0
            continue
        if stage == "end":
            if len(fields) != 3 or fields[1] != "complete":
                raise ValueError(f"{path.name} did not finish")
            attempts = int(fields[2])
            ended = True
            continue
        if stage == "error":
            if projection and len(fields) > 1 and not fields[1].startswith(("category", "settings")):
                outside_scope.append(fields)
                continue
            if len(errors) < 8:
                errors.append(fields)
            continue
        if stage not in GROUP:
            raise ValueError(f"{path.name} unknown stage {stage!r} at row {number}")
        group = GROUP[stage]
        if group not in hashes:
            if projection and stage == "plugin-result" and fields[-1] != "ok":
                outside_scope.append(fields)
            continue
        if group in {"focus-stack", "visible-recipes", "focus-lookup", "category-order", "category-decisions"}:
            coverage.observe(stage, fields, number)
        hashes[group].update(line.rstrip(b"\r\n") + b"\n")
        if b"unresolved/" in line:
            unresolved[stage] += 1
        if stage in {"role", "options"}:
            unresolved[stage] += int(fields[-1])
        if stage == "link" and fields[-1] == "-1":
            unresolved[stage] += 1
        if stage == "input":
            if int(fields[1]) != next_input:
                raise ValueError(f"{path.name} non-contiguous recipe row at {number}")
            next_input += 1
            by_category[fields[3]] -= 1
        if stage == "batch":
            batch_total += int(fields[-1])
            by_category[fields[1]] += int(fields[-1])
        if stage == "settings":
            if len(fields) != 12 or fields[1] not in ("world-ready", "query-start"):
                raise ValueError(f"{path.name} malformed settings at row {number}")
            if fields[1] == "query-start":
                if settings is not None:
                    raise ValueError(f"{path.name} duplicate query-start settings")
                settings = fields
        if (stage == "plugin-result" and fields[-1] != "ok") or (stage == "accept" and fields[-1] == "exception"):
            if len(errors) < 8:
                errors.append(fields)
        if stage == "catalog":
            if len(fields) != 7 or fields[1] not in catalog or int(fields[2]) in catalog[fields[1]]:
                raise ValueError(f"{path.name} malformed catalog at row {number}")
            catalog[fields[1]][int(fields[2])] = fields[3:]
            unresolved[stage] += int(fields[-1])
        if stage == "focus-pass":
            if fields[1] != ("first" if count[stage] == 1 else "last") or count[stage] > 2:
                raise ValueError(f"{path.name} unexpected focus pass at {number}")
            focus_pass = fields[1]
        if stage in {"focus", "result", "result-entry", "focus-total"}:
            if focus_pass is None:
                raise ValueError(f"{path.name} missing focus pass at {number}")
            visible[focus_pass].update(line)
        if stage == "stack":
            label, index = fields[1].split("/", 1)
            key = label, int(index)
            if len(fields) != 6 or label not in queries or int(fields[2]) != stack_count[key]:
                raise ValueError(f"{path.name} inconsistent stack ordinal at {number}")
            stack_count[key] += 1
            stack_order[key].update(line.split(b"\t", 2)[2])
        if stage == "focus" and fields[1] == "minecraft:iron_ingot":
            stack.add(fields[3])
        if stage == "focus-total" and fields[1] == "minecraft:iron_ingot" and int(fields[3]) > 0:
            focus.add(fields[2])
        if stage == "query":
            if len(fields) != 9 or fields[1] not in queries or int(fields[2]) in queries[fields[1]]:
                raise ValueError(f"{path.name} malformed or duplicate query at row {number}")
            queries[fields[1]][int(fields[2])] = fields[3:]
    if not ended:
        raise ValueError(f"{path.name} has no complete footer")
    if not coverage.complete():
        errors.append("incomplete category, lookup or focus rows")
    if not settings or int(settings[-1]) <= 0:
        errors.append("missing query-start settings")
    if scope in ("category", "projection"):
        for stage in ("category-list", "category-entry", "category-decision"):
            if not count[stage]:
                errors.append(f"no {stage} evidence")
        if any(p["entries"] and not p["decisions"] for p in coverage.category_passes):
            errors.append("visible category list with no observed decisions")
    if projection:
        # A projection-only run cannot clear a global correctness failure.
        return {"file": path.name, "generation": generation, "counts": dict(count),
                "category_passes": coverage.category_passes, "outside_scope_failures": outside_scope,
                "unresolved": dict(unresolved), "errors": errors,
                "digests": {g: h.hexdigest() for g, h in hashes.items()}}
    if settings:
        required = set(range(int(settings[-1])))
        if not required or any(set(ids) != required for ids in queries.values()):
            errors.append("incomplete first or last query pass")
        else:
            if list(queries["first"]) != list(queries["last"]):
                errors.append("first and last query pass order differs")
            if "catalog-order" in hashes:
                if catalog["first"] != catalog["last"]:
                    errors.append("first and last full typed catalogs differ")
                for label in catalog:
                    if set(catalog[label]) != required or any(int(c[0]) != 1 or int(c[1]) < int(queries[label][i][1])
                                                             for i, c in catalog[label].items()):
                        errors.append(f"missing or incomplete {label} typed catalog")
            for index in sorted(required):
                if queries["first"][index] != queries["last"][index]:
                    errors.append(f"first and last query {index} differ")
                    names = ("text", "count", "ordered", "item_order", "item_counts", "stack_multiset")
                    query_changes[index] = [k for k, x, y in zip(names, queries["first"][index],
                                                               queries["last"][index]) if x != y]
            # Early drivers emitted only empty and iron. New drivers emit all nonempty results.
            all_stacks = require_all_stacks or any(index > 1 for _, index in stack_count)
            if any(index not in required for _, index in stack_count):
                errors.append("stack evidence has an unknown query index")
            for index in queries["first"]:
                if index not in (0, 1) and not all_stacks:
                    continue
                for label in queries:
                    if index not in queries[label] or stack_count[label, index] != int(queries[label][index][1]):
                        errors.append(f"incomplete {label} stack evidence for query {index}")
                if stack_order["first", index].digest() != stack_order["last", index].digest():
                    errors.append(f"first and last ordered stacks differ for query {index}")
                    changed_stacks.append(index)
    if count["focus-pass"] != 2 or visible["first"].digest() != visible["last"].digest():
        errors.append("first and last visible focus results differ or one pass is missing")
    if len(stack) != 1 or any(len(value) != 64 for value in stack) or not {"INPUT", "OUTPUT"} <= focus:
        errors.append("missing or ambiguous iron_ingot focus or empty INPUT/OUTPUT")
    for stage in ("stack", "result", "result-entry"):
        if not count[stage]:
            errors.append(f"no {stage} evidence")
    if scope == "recipes":
        if (not attempts or batch_total != attempts or count["input"] != attempts or count["accept"] != attempts
                or any(by_category.values())):
            errors.append("registration, declared batch sizes and acceptance totals disagree")
        if count["plugin"] != count["plugin-result"]:
            errors.append("unbalanced plugin trace")
        for stage in ("plugin", "station", "slot", "options", "role", "write", "initial-visibility"):
            if not count[stage]:
                errors.append(f"no {stage} evidence")
        if not any(count[stage] for stage in ("legacy-get", "exact-get", "grouped-get")):
            errors.append("no raw focus lookup evidence")
    if scope == "order" and not count["initial-visibility"]:
        errors.append("missing initial visibility")
    return {"file": path.name, "generation": generation, "counts": dict(count), "focus_stack": sorted(stack),
            "unresolved": {k: n for k, n in unresolved.items() if n}, "errors": errors,
            "declared_minus_inputs": {key: n for key, n in by_category.items() if n},
            "stack_queries": sorted({index for (_, index), n in stack_count.items() if n}),
            "first_last_query_changes": query_changes,
            "first_last_stack_changes": stack_differences(path, changed_stacks) if changed_stacks else {},
            "digests": {g: h.hexdigest() for g, h in hashes.items()}}


def evidence(path, group):
    for number, line in rows(path):
        stage = line.partition(b"\t")[0].decode("utf-8")
        if GROUP.get(stage) == group or (group == "projection-boundaries" and stage.startswith("category-")):
            yield number, line.rstrip(b"\r\n").decode("utf-8")


def difference(left, right, a, b):
    changed = [g for g, digest in a["digests"].items() if digest != b["digests"][g]]
    if a.get("category_passes") != b.get("category_passes"):
        changed.append("projection-boundaries")
    if not changed:
        return None
    group = changed[0]
    for index, (x, y) in enumerate(itertools.zip_longest(evidence(left, group), evidence(right, group)), 1):
        if not x or not y or x[1] != y[1]:
            return {"groups": changed, "first_group": group, "ordinal": index, "left": x, "right": y}
    raise ValueError("trace changed during comparison")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("a1", type=pathlib.Path)
    parser.add_argument("a2", type=pathlib.Path)
    parser.add_argument("b", type=pathlib.Path, nargs="?")
    parser.add_argument("--scope", choices=SCOPES, default="recipes",
                        help="projection compares only client settings and ordered category decisions and lists")
    parser.add_argument("--require-all-stacks", action="store_true",
                        help="reject older traces missing per-stack rows outside empty and iron queries")
    args = parser.parse_args()
    if args.scope == "projection" and args.require_all_stacks:
        parser.error("--scope projection does not inspect stacks")
    files = [p for p in (args.a1, args.a2, args.b) if p]
    if len({p.resolve() for p in files}) != len(files):
        raise ValueError("supply distinct runs for each argument")
    reports = []
    result = {"scope": args.scope, "runs": reports}
    if args.scope == "projection":
        result["limitation"] = "Only environment and category projection checked. No global equivalence claim."
    code = 0
    for index, path in enumerate(files):
        run = scan(path, args.scope, args.require_all_stacks)
        reports.append(run)
        if index:
            label = "A/A" if index == 1 else "A/B"
            delta = difference(files[0], path, reports[0], run)
            result[label] = delta or "matching observed rows"
            if delta:
                result["decision"] = "unstable control" if index == 1 else "investigate first difference"
                code = 1
        # An upstream plugin failure does not invalidate the observed data in the rest
        # of a complete trace. Diagnose A/A, but never open B if either control failed.
        if index == 0:
            continue
        if index == 1:
            failed = [f"A{i}" for i, control in enumerate(reports, 1) if control["errors"]]
            if failed:
                result["control_errors"] = failed
        if run["errors"] or result.get("control_errors"):
            result["decision"] = "incomplete coverage or recorded failure"
            code = 2
        if code:
            break
    if not code:
        if any(r["unresolved"] for r in reports):
            result["decision"] = "unresolved identities remain, manual review required"
            code = 3
        elif args.scope == "projection":
            result["decision"] = "matching category projection only"
        else:
            result["decision"] = "observed stages match, GUI and transfer still require separate evidence"
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return code


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, ValueError, IndexError) as exc:
        print(str(exc), file=sys.stderr)
        sys.exit(2)
