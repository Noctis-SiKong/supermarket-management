"""Rebuild the GUI stage count from the packaged runner's archived Windows logs."""
import argparse
import csv
import re
from collections import Counter
from pathlib import Path
from zipfile import ZipFile


COLUMNS = ("stage", "database_fixture", "pid", "exit", "expected_exit", "named_checks", "log_in_archive")

# These stages end the JVM before GuiDriver prints its total. Match only messages
# emitted by GuiDriver.check, including the asserted database snapshot in fault-no-intent.
HALTED_ASSERTIONS = {
    "image-prepare": (
        r"Signed in as \S+",
        r"Product saved: \d+",
        r"Prepared replacement has no committed v2",
    ),
    "fault-no-intent": (
        r"Signed in as \S+",
        r"Authorized line \S+, original units/value \d+/\d+\.\d+",
        r"Reviewed additional collection \d+\.\d+ on saved draft .+",
        r"Document .+ · .+ · traces=\d+ allocated=.+ loss=\d+ .+ ordinal=\d+",
    ),
}


def count_assertions(stage, lines):
    totals = [int(m[1]) for line in lines if (m := re.fullmatch(r"GUI assertions passed: (\d+)", line))]
    if len(totals) == 1:
        return totals[0]
    if totals or stage not in HALTED_ASSERTIONS:
        raise ValueError(f"{stage}: need a single assertion total or a recognized interrupted-stage format")
    messages = [line[2:] for line in lines if line.startswith("  ")]
    matches = []
    for pattern in HALTED_ASSERTIONS[stage]:
        hits = [message for message in messages if re.fullmatch(pattern, message)]
        if len(hits) != 1:
            raise ValueError(f"{stage}: expected one assertion matching {pattern!r}, found {len(hits)}")
        matches.extend(hits)
    for message in messages:
        if message in matches:
            continue
        if stage == "image-prepare" and re.fullmatch(r"\S+ \{REQUEST_KEY=[^}]+\}", message):
            continue  # Request journal printed by InventoryGuiProbe.audit.
        if stage == "fault-no-intent" and message.startswith("Checked visible labels and rendered table/combo values in "):
            continue  # Screenshot audit, emitted by GuiDriver.shot.
        raise ValueError(f"{stage}: unclassified indented message: {message}")
    return len(matches)


def collect(archive):
    manifests = [name for name in archive.namelist() if re.fullmatch(r"gui/execution-[^/]+\.log", name)]
    if len(manifests) != 1:
        raise ValueError(f"Expected one packaged run manifest, found {len(manifests)}")
    identity, *entries = archive.read(manifests[0]).decode("utf-8-sig").splitlines()
    if not re.fullmatch(r"Git [0-9a-f]{40} \| packaged SHA-256 [0-9A-Fa-f]{64} \| .+", identity):
        raise ValueError(f"Invalid run identity: {identity}")
    rows = []
    for entry in entries:
        stage, exit_field, db = entry.split(" | ")
        native_exit = int(exit_field.removeprefix("native exit "))
        _, separator, store = db.replace("\\", "/").rpartition("/databases/")
        if not separator or not store.endswith("/store"):
            raise ValueError(f"Unexpected fixture path in run manifest: {db}")
        fixture = store.removesuffix("/store")
        path = f"gui/{fixture}/{stage}.log"
        lines = archive.read(path).decode("utf-8-sig").splitlines()
        prefix = f"Stage {stage} | database {db} | JVM "
        pid = lines[0].removeprefix(prefix)
        if not lines[0].startswith(prefix) or not pid.isdigit():
            raise ValueError(f"{path}: header does not identify this stage and database")
        expected = 43 if stage == "fault-no-intent" else 0
        if native_exit != expected or (expected == 0 and not any(re.fullmatch(rf"PASS {re.escape(stage)}(?: .+)?", line) for line in lines)):
            raise ValueError(f"{path}: unexpected stage completion, native exit {native_exit}")
        rows.append((stage, fixture, pid, native_exit, expected, count_assertions(stage, lines), path))
    if not rows or len({row[-1] for row in rows}) != len(rows):
        raise ValueError("Missing or duplicate stage paths in the run manifest")
    return identity, rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path, help="Original acceptance ZIP (read only)")
    parser.add_argument("--csv", type=Path, help="Write the regenerated stage index after reading every log")
    args = parser.parse_args()
    if args.csv and args.csv.resolve() == args.archive.resolve():
        parser.error("The output CSV must be separate from the original ZIP")
    with ZipFile(args.archive) as archive:
        identity, rows = collect(archive)
    if args.csv:
        with args.csv.open("w", encoding="utf-8-sig", newline="") as out:
            writer = csv.writer(out)
            writer.writerow(COLUMNS)
            writer.writerows(rows)
    print(identity)
    for stage, fixture, pid, native, _, count, _ in rows:
        if stage in HALTED_ASSERTIONS:
            print(f"{fixture}/{stage}: {count} named checks (PID {pid}, native exit {native})")
    print(f"{len(rows)} stages, {len({row[1] for row in rows})} databases, {sum(row[5] for row in rows)} named checks")
    print(f"Native exits: {dict(sorted(Counter(row[3] for row in rows).items()))}")


if __name__ == "__main__":
    main()
