#!/usr/bin/env bash
# Test everything that does not need Android on this PC. ScanTest holds a check recorded on a real car, so it is not published.
set -euo pipefail
cd "$(dirname "$0")/.."
T=$(mktemp -d); trap 'rm -rf "${T:?}"' EXIT
J=app/src/com/g70/obd
java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -Xlint:-options -encoding UTF-8 -d "$T" $J/{Scan,Dtc,Live,Obd,Road,Session,Gear,Rules,Care,Trip,Recorder,Report,Qr,Share,Units,Turbo,Service}.java test/*.java
[ ! -f test/ScanTest.java ] || java -cp "$T" com.g70.obd.ScanTest
java -cp "$T" com.g70.obd.LiveTest
java -cp "$T" com.g70.obd.TurboTest
java -cp "$T" com.g70.obd.SessionTest
java -cp "$T:app/assets" com.g70.obd.HelpTest
