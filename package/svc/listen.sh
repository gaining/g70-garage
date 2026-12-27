#!/system/bin/sh
# NEMESIS service: save the car's own trouble code checks for the app.
#
# The head unit's telematics software asks each control unit for its codes. Questions and
# answers pass through MicomD, which logs them. This only reads that log: it never sends
# anything to the car. Lines are kept only if they are about trouble codes, which matters
# because the same log also carries the VIN (service 22 F1 90): that is never written down.
# Toolbox shell only: no cut/sed/awk/head/tail.
export PATH=/sbin:/vendor/bin:/system/sbin:/system/bin:/system/xbin
STATE=${STATE:-/data/nemesis/g70-obd}
LOG=$STATE/scan.log
MAX=${MAX:-2000}            # lines (about 100 checks) before the log becomes scan.log.1

umask 022
mkdir -p "$STATE" || { echo "cannot create $STATE"; sleep 60; exit 1; }
chmod 755 "$STATE"
[ -f "$LOG" ] || : > "$LOG"
chmod 644 "$LOG"
until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 2; done
echo "listening for the car's own checks"

while :; do
    logcat -v time MicomD:V '*:S' 2>/dev/null | while read -r l; do
        [ -d /proc/$$ ] || exit 0      # the service was stopped or updated: do not write beside its successor
        case "$l" in
            *'ff c7 40 80 40 '*) d=c; h=${l#*ff c7 40 80 40 } ;;
            *'ff 40 c7 80 c0 '*) d=m; h=${l#*ff 40 c7 80 c0 } ;;
            *) continue ;;
        esac
        # h: unit, two length bytes, then the message. Keep trouble code messages only.
        case "$h" in
            ??' '??' '??' 19 02 '*|??' '??' '??' 18 '*) [ $d = c ] || continue ;;
            ??' '??' '??' 59 02 '*|??' '??' '??' 58 '*|??' '??' '??' 7f 19 '*|??' '??' '??' 7f 18 '*) [ $d = m ] || continue ;;
            *) continue ;;
        esac
        r="$(date +%Y)-${l%% [A-Z]/*} $d $h"
        # logcat repeats its buffer when it is started again.
        grep -F -q -e "$r" "$LOG" && continue
        n=0
        while read -r x; do n=$((n + 1)); done < "$LOG"
        [ $n -ge $MAX ] && { cat "$LOG" > "$LOG.1"; chmod 644 "$LOG.1"; : > "$LOG"; }
        echo "$r" >> "$LOG"
    done
    sleep 5
done
