#!/bin/sh
# Usage: sh run-linux.sh /absolute/path/to/jdk-25
set -eu
jdk=${1:?Provide the absolute path to a Linux JDK 25}
root=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
build=$(mktemp -d "${TMPDIR:-/tmp}/escoria-packaged-routine.XXXXXXXX")
mkdir -p "$build/classes" "$build/input"
"$jdk/bin/javac" -encoding UTF-8 -d "$build/classes" "$root/src/proof/Proof.java"
"$jdk/bin/jar" --create --file "$build/input/proof.jar" -C "$build/classes" .
"$jdk/bin/jlink" --add-modules java.base,java.compiler,jdk.compiler,jdk.zipfs --output "$build/runtime"
"$jdk/bin/jpackage" --type app-image --name RoutineProof --input "$build/input" --main-jar proof.jar --main-class proof.Proof --runtime-image "$build/runtime" --dest "$build/dist"
# No external JDK on PATH or in standard Java environment variables.
env -u JAVA_HOME -u JAVA_TOOL_OPTIONS -u JDK_JAVA_OPTIONS -u CLASSPATH PATH=/usr/bin:/bin "$build/dist/RoutineProof/bin/RoutineProof" "$build/owner"
printf 'Artifacts: %s\n' "$build"
