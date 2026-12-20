#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$root"

if [[ $# -gt 1 ]]; then
    echo "Usage: $0 [--skip-minecraft|--help]" >&2
    exit 2
fi

case "${1:-}" in
    "") exec ./gradlew setupSources ;;
    --skip-minecraft) exec ./gradlew setupPaperSources ;;
    --help|-h) echo "Usage: $0 [--skip-minecraft|--help]" ;;
    *) echo "Usage: $0 [--skip-minecraft|--help]" >&2; exit 2 ;;
esac
