#!/bin/sh
# Compiles the real ZipUtils/FileUtils (no Android needed) and runs the archive guard tests.
set -e
cd "$(dirname "$0")"
SRC=../../app_mojo/src/main/java/git/artdeell/mojo/utils
OUT=$(mktemp -d)
javac -d "$OUT" stubs/org/apache/commons/io/IOUtils.java "$SRC/ZipUtils.java" "$SRC/FileUtils.java" ArchiveGuardTest.java
java -cp "$OUT" ArchiveGuardTest
