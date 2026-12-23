#!/usr/bin/env bash
set -e
MODE="${1:-patch}"
FILE="version.properties"
MAJ=$(grep VERSION_MAJOR "$FILE" | cut -d= -f2)
MIN=$(grep VERSION_MINOR "$FILE" | cut -d= -f2)
PAT=$(grep VERSION_PATCH "$FILE" | cut -d= -f2)

case "$MODE" in
  patch) PAT=$((PAT + 1)) ;;
  minor) MIN=$((MIN + 1)); PAT=0 ;;
  major) MAJ=$((MAJ + 1)); MIN=0; PAT=0 ;;
  none) ;;
  *) echo "Использование: bash bump.sh [patch|minor|major|none]"; exit 1 ;;
esac

cat << VEOF > "$FILE"
VERSION_MAJOR=$MAJ
VERSION_MINOR=$MIN
VERSION_PATCH=$PAT
VEOF
echo "Версия: $MAJ.$MIN.$PAT"
