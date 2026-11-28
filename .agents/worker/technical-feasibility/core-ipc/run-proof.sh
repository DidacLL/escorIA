#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SRC_DIR="$SCRIPT_DIR/src"
OUT_DIR="$SCRIPT_DIR/out"

if command -v javac >/dev/null 2>&1 && javac -version 2>&1 | grep -q "25\."; then
  JAVAC_BIN="javac"
  JAVA_BIN="java"
elif [[ -x "$HOME/.jdks/temurin-25/bin/javac" ]]; then
  JAVAC_BIN="$HOME/.jdks/temurin-25/bin/javac"
  JAVA_BIN="$HOME/.jdks/temurin-25/bin/java"
else
  echo "JDK 25 not found on PATH or in ~/.jdks/temurin-25" >&2
  exit 1
fi

rm -rf "$OUT_DIR"
mkdir -p "$OUT_DIR"
"$JAVAC_BIN" -d "$OUT_DIR" "$SRC_DIR"/*.java
"$JAVA_BIN" -cp "$OUT_DIR" ProofRunner
