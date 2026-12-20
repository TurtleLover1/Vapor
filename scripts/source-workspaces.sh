#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
forge="$root/upstream/forge"
paper="$root/upstream/paper"
paper_base=refs/vapor/paper-base
paper_projects=(PaperSpigot-API PaperSpigot-Server)

check_pin() {
    local name="$1" checkout="$root/upstream/$1" actual expected
    expected="$(sed -n "s/^${name}_revision=//p" "$root/gradle.properties" | tr -d '\r')"
    actual="$(git -C "$checkout" rev-parse HEAD)"
    if [[ -z "$expected" || "$actual" != "$expected" || -n "$(git -C "$checkout" rev-parse --show-prefix)" ]]; then
        printf 'Expected %s at %s, found %s\n' "$checkout" "$expected" "$actual" >&2
        exit 1
    fi
}

apply_patch() {
    local checkout="$1" patch="$2"
    [[ -s "$patch" ]] || return 0
    if git -C "$checkout" apply --ignore-space-change --reverse --check "$patch" 2>/dev/null; then
        return
    fi
    git -C "$checkout" apply --ignore-space-change "$patch"
}

apply_patch_tree() {
    local checkout="$1" directory="$2" patch
    [[ -d "$directory" ]] || return 0
    while IFS= read -r -d '' patch; do
        apply_patch "$checkout" "$patch"
    done < <(find "$directory" -type f -name '*.patch' -print0 | sort -z)
}

paper_sources() {
    git -C "$paper" submodule update --init Bukkit CraftBukkit
    local project needs_setup=false
    for project in "${paper_projects[@]}"; do
        if ! git -C "$paper/$project" show-ref --verify --quiet "$paper_base" 2>/dev/null; then
            needs_setup=true
            break
        fi
    done
    if "$needs_setup"; then
        # Paper's upstream script hard-resets generated repositories. Protect edits on reruns.
        for project in Spigot-API Spigot-Server "${paper_projects[@]}"; do
            if [[ -e "$paper/$project" ]]; then
                printf 'Move the existing %s workspace aside before generating Paper sources.\n' "$paper/$project" >&2
                exit 1
            fi
        done
        (
            cd "$paper"
            GIT_COMMITTER_NAME="Vapor Build" GIT_COMMITTER_EMAIL=vapor@localhost bash ./applyPatches.sh
        )
        for project in "${paper_projects[@]}"; do
            git -C "$paper/$project" update-ref "$paper_base" HEAD
        done
    fi
    for project in "${paper_projects[@]}"; do
        apply_patch_tree "$paper/$project" "$root/patches/paper/$project"
    done
}

patch_path() {
    local kind="$1" source="$2"
    case "$kind:$source" in
        forge:fml/src/main/java/*) printf '%s.patch' "${source#fml/src/main/java/}" ;;
        forge:src/main/java/*|paper:src/main/java/*) printf '%s.patch' "${source#src/main/java/}" ;;
        minecraft:patches/minecraft/*) printf '%s' "${source#patches/minecraft/}" ;;
        minecraft:fml/patches/minecraft/*) printf 'fml/%s' "${source#fml/patches/minecraft/}" ;;
        *) printf '%s.patch' "$source" ;;
    esac
}

patch_edits() {
    sed -n -e 's/\r$//' -e '/^--- /d' -e '/^+++ /d' -e '/^[+-]/p'
}

export_patch_tree() (
    local checkout="$1" destination="$2" base="$3" kind="$4"
    shift 4
    local work source relative patch
    work="$(mktemp -d "$root/patches/.export.XXXXXX")"
    work="$(cd "$work" && pwd -P)"
    if [[ "$(dirname "$work")" != "$root/patches" ]]; then
        printf 'Patch export directory is outside the workspace: %s\n' "$work" >&2
        exit 1
    fi
    trap 'find "$work" -depth -delete' EXIT
    mkdir "$work/patches"

    git -C "$checkout" diff --no-renames --name-only -z "$base" -- "$@" > "$work/paths"
    while IFS= read -r -d '' source; do
        # ForgeGradle can rewrite context and line offsets for unchanged Minecraft edits.
        if [[ "$kind" == minecraft && -f "$checkout/$source" ]] &&
            git -C "$checkout" cat-file -e "$base:$source" 2>/dev/null &&
            cmp -s <(git -C "$checkout" show "$base:$source" | patch_edits) \
                <(patch_edits < "$checkout/$source"); then
            continue
        fi

        relative="$(patch_path "$kind" "$source")"
        patch="$work/patches/$relative"
        if [[ -e "$patch" ]]; then
            printf 'Multiple source files map to %s/%s\n' "$destination" "$relative" >&2
            exit 1
        fi
        mkdir -p "$(dirname "$patch")"
        git -C "$checkout" diff --no-renames --binary "$base" -- ":(literal)$source" > "$patch"
    done < "$work/paths"

    if [[ -d "$destination" ]]; then
        while IFS= read -r -d '' patch; do
            relative="${patch#"$destination"/}"
            if [[ ! -f "$work/patches/$relative" ]]; then
                rm -- "$patch"
            fi
        done < <(find "$destination" -type f -name '*.patch' -print0)
    fi
    while IFS= read -r -d '' patch; do
        relative="${patch#"$work/patches"/}"
        mkdir -p "$(dirname "$destination/$relative")"
        mv -f -- "$patch" "$destination/$relative"
    done < <(find "$work/patches" -type f -name '*.patch' -print0)
)

case "${1:-}" in
    init)
        for name in forge paper; do
            if [[ ! -e "$root/upstream/$name/.git" ]]; then
                git -C "$root" submodule update --init "upstream/$name"
            fi
            check_pin "$name"
        done
        ;;
    forge)
        check_pin forge
        apply_patch "$forge" "$root/patches/toolchain/forge/build.gradle.patch"
        apply_patch_tree "$forge" "$root/patches/forge"
        apply_patch_tree "$forge" "$root/patches/minecraft"
        ;;
    paper)
        check_pin paper
        paper_sources
        ;;
    export-forge)
        check_pin forge
        export_patch_tree "$forge" "$root/patches/forge" HEAD forge src fml/src
        ;;
    export-minecraft)
        check_pin forge
        git -C "$forge" add -N -- patches/minecraft/net/minecraft fml/patches/minecraft/net/minecraft
        export_patch_tree "$forge" "$root/patches/minecraft" HEAD minecraft \
            patches/minecraft/net/minecraft fml/patches/minecraft/net/minecraft
        ;;
    export-paper)
        check_pin paper
        for project in "${paper_projects[@]}"; do
            export_patch_tree "$paper/$project" "$root/patches/paper/$project" "$paper_base" paper
        done
        ;;
    *)
        printf 'Unknown source workspace operation: %s\n' "${1:-}" >&2
        exit 2
        ;;
esac
