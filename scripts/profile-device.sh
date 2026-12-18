#!/usr/bin/env bash
# Usage: bash scripts/profile-device.sh 300 org.lichtkreis.rss.preview
# Record local evidence without resetting battery stats or changing the phone.
set -euo pipefail
seconds=${1:-300}
pkg=${2:-org.lichtkreis.rss.preview}
[[ $seconds =~ ^[1-9][0-9]*$ && $pkg =~ ^org\.lichtkreis\.rss(\.preview)?$ ]] || exit 2
adb get-state >/dev/null
adb shell pm path "$pkg" | grep -q 'package:'
out="profile-$(date +%Y%m%d-%H%M%S)"
mkdir -m 700 "$out"
snapshot() {
    adb shell dumpsys battery > "$out/$1-battery.txt"
    adb shell dumpsys batterystats "$pkg" > "$out/$1-power.txt"
    adb shell dumpsys gfxinfo "$pkg" framestats > "$out/$1-frames.txt"
}
snapshot start
echo 'elapsed_s,pss_kib,rss_kib' > "$out/memory.csv"
start=$SECONDS
while :; do
    elapsed=$((SECONDS-start))
    adb shell dumpsys meminfo "$pkg" > "$out/mem-$elapsed.txt"
    awk -v t="$elapsed" '/TOTAL PSS:/{p=$3;r=$6}END{print t "," p "," r}' "$out/mem-$elapsed.txt" >> "$out/memory.csv"
    ((elapsed < seconds)) || break
    sleep "$((seconds-elapsed<15?seconds-elapsed:15))"
done
snapshot end
awk -F, 'NR>1 && $2+0>0{n++;s+=$2;if($2+0>peak)peak=$2+0}END{if(n)printf "Mean PSS %.1f MiB, peak %.1f MiB (%d samples)\n",s/n/1024,peak/1024,n}' "$out/memory.csv"
awk '/Charge counter:/{v[++n]=$NF}END{if(n==2 && v[1]>0 && v[2]>0)printf "Whole device charge change %+.2f mAh\n",(v[2]-v[1])/1000}' "$out"/{start,end}-battery.txt
echo "Reports in $out. Compare matched runs on battery. Charge change includes all apps."
