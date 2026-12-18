#!/usr/bin/env bash
set -euo pipefail

usage() {
    echo "Usage: $0 [--skip-minecraft]" >&2
}

setup_minecraft=true
if [[ $# -gt 1 ]]; then
    usage
    exit 2
fi

if [[ $# -eq 1 ]]; then
    if [[ "$1" == "--skip-minecraft" ]]; then
        setup_minecraft=false
    else
        usage
        exit 2
    fi
fi

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
spigot="$root/upstream/spigot"
forge="$root/upstream/forge"

if [[ "$setup_minecraft" == true ]]; then
    java_version="$(java -version 2>&1 | head -n 1)"
    if [[ ! "$java_version" =~ version\ \"1\.8|openjdk\ version\ \"1\.8 ]]; then
        echo "Forge 1.7.10 source setup requires JDK 8; found: $java_version" >&2
        exit 1
    fi
fi

git -C "$root" submodule update --init upstream/spigot upstream/forge

# The original CraftBukkit GitHub repository was removed; this mirror retains
# the exact commit referenced by the pinned Spigot 1.7.10 source.
git -C "$spigot" config submodule.CraftBukkit.url https://github.com/zachbr/CraftBukkit.git
git -C "$spigot" submodule update --init Bukkit CraftBukkit

(
    cd "$spigot"
    ./applyPatches.sh
)

if [[ "$setup_minecraft" == true ]]; then
    (
        cd "$forge"
        ./gradlew setupDecompWorkspace
    )
fi
