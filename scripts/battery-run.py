"""Bracket a long Android battery trial with two ADB snapshots. No polling or counter resets."""
import argparse
import datetime
from pathlib import Path
import re
import shutil
import subprocess
import time


def snapshot(adb, package, destination, stage):
    def shell(*words):
        return subprocess.check_output([adb, "shell", *words], text=True, timeout=60, errors="replace")

    if "package:" not in shell("pm", "path", package):
        raise SystemExit("Package unavailable on this device")
    raw = shell("dumpsys", "battery")
    if re.search(r"powered:\s*true", raw, re.I):
        raise SystemExit("Disconnect charging and use wireless ADB. Trial invalid while powered.")
    data = {}
    for label in ["level", "scale", "temperature", "Charge counter"]:
        match = re.search(r"^\s*" + label + r":\s*(-?\d+)", raw, re.M)
        if match:
            data[label] = int(match[1])
    stats = shell("dumpsys", "batterystats", package)
    (destination / (stage + "-stats.txt")).write_text(stats, encoding="utf8")
    (destination / (stage + "-battery.txt")).write_text(raw, encoding="utf8")
    return data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("trial", choices=["static", "aurora", "ribbons", "sync-on", "sync-off"])
    parser.add_argument("--minutes", type=int, default=60)
    parser.add_argument("--adb", default=shutil.which("adb"))
    parser.add_argument("--production", action="store_true")
    args = parser.parse_args()
    if not args.adb or args.minutes <= 0:
        parser.error("Specify ADB and a positive duration.")
    package = "org.lichtkreis.rss" + ("" if args.production else ".preview")
    serial = subprocess.check_output([args.adb, "get-serialno"], timeout=15)
    destination = Path(datetime.datetime.now().strftime("profile-%Y%m%d-%H%M%S-") + args.trial)
    destination.mkdir(mode=0o700)
    before = snapshot(args.adb, package, destination, "start")
    start = time.monotonic()
    print("Recording", args.trial, package, "in", destination, flush=True)
    time.sleep(args.minutes * 60)
    if subprocess.check_output([args.adb, "get-serialno"], timeout=15) != serial:
        raise SystemExit("Different device at end of run")
    after = snapshot(args.adb, package, destination, "end")
    seconds = time.monotonic() - start
    lines = [args.trial, package, f"Elapsed {seconds:.1f} s", f"Start {before}", f"End {after}"]
    field = "Charge counter"
    if before.get(field, 0) > 0 and after.get(field, 0) > 0:
        delta = (before[field] - after[field]) / 1000
        lines.append(f"Whole-device discharge {delta:.2f} mAh, average {delta * 3600 / seconds:.2f} mA")
        if delta <= 0:
            lines.append("No measurable discharge. Check charging state and device counters.")
    else:
        lines.append("No usable charge counter. Compare battery level and package statistics.")
    lines.append("All apps and the display contribute. Charging and screen state between snapshots are unverified.")
    report = "\n".join(lines)
    (destination / "summary.txt").write_text(report + "\n", encoding="utf8")
    print(report)


if __name__ == "__main__":
    main()
