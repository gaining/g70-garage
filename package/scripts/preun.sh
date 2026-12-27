#!/system/bin/sh
# NEMESIS runs this on an update too: then keep the history. The new version is waiting in
# the stage folder during an update.
for s in /data/nemesis/stage /data/local/tmp/nemesis/stage; do
    [ -d "$s/g70.obd" ] && { echo "update: keeping the history"; exit 0; }
done
rm -rf /data/nemesis/g70-obd
exit 0
