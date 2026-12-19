#!/usr/bin/env bash
set -euo pipefail

usage() {
    echo "Usage: $0 [--skip-minecraft|--help]" >&2
}

setup_minecraft=true
case "${1:-}" in
    "")
        ;;
    --skip-minecraft)
        ;;
    --help|-h)
        usage
        exit 0
        ;;
    *)
        usage
        exit 2
        ;;
esac

if [[ $# -gt 1 ]]; then
    usage
    exit 2
fi
[[ "${1:-}" == "--skip-minecraft" ]] && setup_minecraft=false

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
spigot="$root/upstream/spigot"
forge="$root/upstream/forge"

if [[ "$setup_minecraft" == true ]]; then
    java_spec="$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^[[:space:]]*java.version = //p' | head -n 1)"
    java_spec="${java_spec:-unknown}"
    if [[ "$java_spec" != 1.8* ]]; then
        echo "Forge 1.7.10 source setup requires JDK 8; found Java $java_spec" >&2
        exit 1
    fi
fi

git -C "$root" submodule update --init upstream/spigot upstream/forge

# Verify the top-level checkouts before changing generated patch workspaces.
read_property() {
    sed -n "s/^${1}=//p" "$root/gradle.properties" | head -n 1
}

verify_revision() {
    local checkout="$1"
    local property="$2"
    local expected
    expected="$(read_property "$property")"
    if [[ -z "$expected" ]]; then
        echo "Missing $property in gradle.properties" >&2
        exit 1
    fi
    local actual
    actual="$(git -C "$checkout" rev-parse HEAD)"
    if [[ "$actual" != "$expected" ]]; then
        echo "$checkout is at $actual; expected $expected" >&2
        exit 1
    fi
}

verify_revision "$spigot" spigot_revision
verify_revision "$forge" forge_revision

# The original CraftBukkit GitHub repository was removed; this mirror retains
# the exact commit referenced by the pinned Spigot 1.7.10 source.
git -C "$spigot" config submodule.CraftBukkit.url https://github.com/zachbr/CraftBukkit.git
git -C "$spigot" submodule update --init Bukkit CraftBukkit
verify_revision "$spigot/Bukkit" spigot_bukkit_revision
verify_revision "$spigot/CraftBukkit" spigot_craftbukkit_revision

mkdir -p "$spigot/CraftBukkit-Patches"
cp "$root/patches/spigot/0157-Add-Vapor-lifecycle-bridge.patch" \
    "$spigot/CraftBukkit-Patches/0157-Add-Vapor-lifecycle-bridge.patch"

(
    cd "$spigot"
    ./applyPatches.sh
)

if [[ "$setup_minecraft" == true ]]; then
    fml_patch="$root/patches/forge/FMLCommonHandler.java.patch"
    fml_source="$forge/fml/src/main/java/cpw/mods/fml/common/FMLCommonHandler.java"
    if [[ -f "$fml_source" ]] && ! grep -q '// Vapor start -' "$fml_source"; then
        git -C "$forge" apply --check "$fml_patch"
        git -C "$forge" apply "$fml_patch"
    fi

    cp "$root/patches/minecraft/MinecraftServer.java.patch" \
        "$forge/patches/minecraft/net/minecraft/server/MinecraftServer.java.patch"

    (
        cd "$forge"
        ./gradlew setupForge
    )
fi
