"""Sample an attached device without resetting its counters or changing settings."""
import argparse
import csv
import datetime
import math
from pathlib import Path
import re
import shutil
import statistics
import subprocess
import time


def frames(text):
    """Return one record per rendered frame, excluding flagged/incomplete rows."""
    header = None
    for line in text.splitlines():
        values = line.strip().rstrip(",").split(",")
        if values[0] == "Flags":
            header = values
            continue
        if not header or len(values) != len(header):
            continue
        try:
            row = dict(zip(header, map(int, values)))
            begin, end = row["IntendedVsync"], row["FrameCompleted"]
            if row["Flags"] or not 0 < begin < end < 2**63 - 1:
                continue
            deadline = row.get("FrameDeadline", 0)
            missed = int(end > deadline) if begin < deadline < 2**63 - 1 else None
            yield (begin, end), (end - begin) / 1e6, missed
        except (ValueError, KeyError):
            continue


def counter(text, pattern):
    match = re.search(pattern, text)
    return int(match[1]) if match else None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default=shutil.which("adb"))
    parser.add_argument("--seconds", type=int, default=120)
    parser.add_argument("--production", action="store_true")
    args = parser.parse_args()
    if args.seconds < 1 or not args.adb:
        parser.error("Provide --adb PATH or put adb on PATH, and use a positive duration")
    package = "org.lichtkreis.rss" + ("" if args.production else ".preview")

    def query(*command):
        return subprocess.check_output([args.adb, "shell", *command], timeout=30,
                                       text=True, errors="replace")

    def battery():
        return counter(query("dumpsys", "battery"), r"Charge counter:\s*(\d+)")

    def sample():
        return list(frames(query("dumpsys", "gfxinfo", package, "framestats")))

    if "package:" not in query("pm", "path", package):
        parser.error("Install the selected package and open it first")
    output = Path(datetime.datetime.now().strftime("profile-%Y%m%d-%H%M%S"))
    output.mkdir(mode=0o700)
    initial = battery()
    baseline = sample()
    cutoff = max((key[0] for key, _, _ in baseline), default=0)
    observed = {}
    pss = []
    start = time.monotonic()
    print("Recording", package, "in", output, flush=True)
    with (output / "memory.csv").open("w", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(["elapsed_s", "pss_kib", "rss_kib"])
        while True:
            mem = query("dumpsys", "meminfo", package)
            value = counter(mem, r"TOTAL PSS:\s*(\d+)")
            rss = counter(mem, r"TOTAL RSS:\s*(\d+)")
            if value:
                pss.append(value)
            writer.writerow([round(time.monotonic() - start, 2), value, rss])
            for key, ms, late in sample():
                if key[0] > cutoff:
                    observed[key] = (ms, late)
            remaining = args.seconds - (time.monotonic() - start)
            if remaining <= 0:
                break
            time.sleep(min(5, remaining))
    final = battery()
    with (output / "frames.csv").open("w", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(["intended_vsync_ns", "completed_ns", "duration_ms", "missed_deadline"])
        for (begin, end), (ms, late) in sorted(observed.items()):
            writer.writerow([begin, end, ms, late])
    lines = [package, f"Elapsed {time.monotonic()-start:.1f} s"]
    if pss:
        lines.append(f"PSS median {statistics.median(pss)/1024:.1f} MiB, peak {max(pss)/1024:.1f} MiB")
    else:
        lines.append("No PSS samples available")
    if observed:
        times = sorted(t for t, _ in observed.values())
        late = [m for _, m in observed.values() if m is not None]
        lines.append(f"{len(times)} sampled frames, median {statistics.median(times):.1f} ms, "
                     f"p95 {times[math.ceil(len(times)*.95)-1]:.1f} ms")
        if late:
            lines.append(f"{sum(late)} of {len(late)} frames with a reported deadline missed it")
    else:
        lines.append("No new completed frames reported")
    if initial and final:
        lines.append(f"Whole-device charge change {(final-initial)/1000:+.2f} mAh")
    lines.append("Frame samples can have gaps. Charge includes other apps and the profiler.")
    report = "\n".join(lines) + "\n"
    (output / "summary.txt").write_text(report, encoding="utf8")
    print(report)


if __name__ == "__main__":
    main()
