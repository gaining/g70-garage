#!/system/bin/sh
# NEMESIS service: reads the head unit's own live values for the app (com.g70.obd.Feed).
# Needs root because the head unit's services only answer root and the system.
export PATH=/sbin:/vendor/bin:/system/sbin:/system/bin:/system/xbin
umask 022
mkdir -p /data/nemesis/g70-obd
until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 2; done
while :; do
    p=$(pm path com.g70.obd)
    p=${p#package:}
    [ -n "$p" ] && ANDROID_DATA=/data CLASSPATH=$p:/system/framework/com.hkmc.ext.hcan.jar \
        app_process /system/bin com.g70.obd.Feed $FEED_ARGS 2>&1
    sleep 10
done
