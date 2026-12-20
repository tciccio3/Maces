#!/usr/bin/env bash
set -e
command -v mvn >/dev/null || { echo "Maven not found. Install JDK 21 and Maven first."; exit 1; }
mvn -B clean package
echo
echo "Done. Your plugin is target/MythicMaces-1.0.0.jar"
