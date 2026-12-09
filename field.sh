#!/bin/sh
# Unix shell script to run the JVM target using Gradle Wrapper
# This script works both from command line and when double-clicked in a file browser

# Get the directory where this script is located. Note INVOKED_FROM: a workspace
# path typed on the command line has to resolve against the directory the user is
# standing in, which the cd below is about to leave.
DIR="$(cd "$(dirname "$0")" && pwd)"
INVOKED_FROM="$PWD"
cd "$DIR" || exit 1

# --- launcher arguments ----------------------------------------------------------
#
# The backend already parses --workspace and --document itself (afield.arguments.option),
# and this script has always forwarded "$@" to it, so those flags reached it either way.
# They are handled here as well because three things can only be done out here: resolving a
# relative path against INVOKED_FROM rather than $DIR; rejecting a typo *before* the
# minutes of Gradle that run before the backend ever looks at its arguments; and
# printing which workspace a bare launch is about to open.
#
# The choice is remembered per checkout, in .afield-local/last-workspace.txt beside this
# script (gitignored), so a sibling clone or worktree no longer decides what this one
# opens. A checkout that has never recorded one falls back to the machine-wide
# ~/.afield/last-workspace.txt, which is where every checkout wrote before. The backend
# writes the file, not this script; AFIELD_WORKSPACE_PREFERENCE_FILE tells it where.

CHECKOUT_WORKSPACE_PREFERENCE_FILE="$DIR/.afield-local/last-workspace.txt"
WORKSPACE_PREFERENCE_FILE="$HOME/.afield/last-workspace.txt"
export AFIELD_WORKSPACE_PREFERENCE_FILE="$CHECKOUT_WORKSPACE_PREFERENCE_FILE"
DEFAULT_WORKSPACE="$HOME/Documents/AFieldWorkspace"

usage() {
    cat <<EOF
Usage: ./field.sh [<workspace>] [options] [backend arguments]

Builds Field, then launches the backend and the Electron window together.

  <workspace>              the directory holding your Field documents; a bare
                           first argument is taken as the workspace
  -w, --workspace <path>   the same, stated explicitly
  --workspace=<path>       the same again
  -d, --document <name>    open this document straight away instead of the
                           welcome page, and instead of whatever was open last
  --document=<name>        the same again
  --read-only              open documents without writing back to them
  --server-only            build and run the server without Electron or native UI bridges
  --setup                  reopen the independent Kotlin welcome/setup tool
  --check-install          check platform, tools and Git LFS without downloading or building
  --offline                build from Gradle's cached dependencies without
                           touching the network (also AFIELD_OFFLINE=1)
  --print-workspace        print the workspace this launch would use, then exit
  -h, --help               show this message

Use --read-only for a document that lives inside a repository. Opening one
normally writes into its folder — Field saves the editor's cursor position, the
box frames, a backup, history metrics, an operation transcript and a screenshot
— which turns the folder dirty in git just from looking at the document. With
--read-only Field loads it, runs it, and never writes back:

  ./field.sh dev_docs/agents/demos/midi_clip --read-only

A single document works too — a folder holding a metadata.edn, or that file
itself. Either as the workspace argument or after -d, that names the document to
open and the workspace is the folder above it, which is where a document lives.

  ./field.sh -d myDocument                  in the remembered workspace
  ./field.sh ~/Documents/AFieldWorkspace -d myDocument
  ./field.sh ~/Documents/AFieldWorkspace/myDocument     the same, as one path

A document named here has to exist already: Field creates a document that does
not, so a typo would otherwise open an empty new one under that name.

With no workspace given, Field reopens the one this checkout last used, recorded in
  $CHECKOUT_WORKSPACE_PREFERENCE_FILE
or, if this checkout has never recorded one, the machine-wide
  $WORKSPACE_PREFERENCE_FILE
that every checkout used to share. Naming a workspace here makes it this checkout's
remembered one for next time.

Any other argument is passed through to the backend unchanged. See also
AFIELD_SKIP_BUILD=1 to skip the build check, and PORT to move off 9092.
EOF
}

absolute_workspace_path() {
    # Expand the way the user's shell would have, had they not quoted it.
    case "$1" in
        "~")   printf '%s' "$HOME" ;;
        "~/"*) printf '%s%s' "$HOME" "${1#\~}" ;;
        /*)    printf '%s' "$1" ;;
        *)     printf '%s/%s' "$INVOKED_FROM" "$1" ;;
    esac
}

# What makes a directory a Field document rather than an ordinary folder: the
# metadata file the backend writes. Both names have to count, because the welcome
# page lists both (welcomeDirCandidates takes either SavingContext.METADATA_EDN or
# METADATA_JSON) — recognising only one would reject a document that opens fine.
is_document_dir() {
    [ -f "$1/metadata.edn" ] || [ -f "$1/metadata.json" ]
}

# Sets FIELD_WORKSPACE, plus FIELD_DOCUMENT when what was named turns out to be a
# document rather than a workspace. Both spellings get typed: dev_docs hands out
# `./field.sh <folder holding a metadata.edn>` and `./field.sh <...>/metadata.edn`,
# and a document folder passed straight through as the workspace would open a
# workspace that merely looks empty — its documents are its *subdirectories*.
resolve_workspace_request() {
    RAW="$(absolute_workspace_path "$1")"
    FIELD_DOCUMENT=""
    case "$RAW" in
        */metadata.edn|*/metadata.json) FIELD_DOCUMENT="${RAW%/*}" ;;
        *) is_document_dir "$RAW" && FIELD_DOCUMENT="$RAW" ;;
    esac
    if [ -n "$FIELD_DOCUMENT" ]; then
        RAW="$(dirname "$FIELD_DOCUMENT")"
        FIELD_DOCUMENT="$(basename "$FIELD_DOCUMENT")"
    fi
    if [ -d "$RAW" ]; then
        FIELD_WORKSPACE="$( cd "$RAW" && pwd )"
    else
        FIELD_WORKSPACE="$RAW"
    fi
}

# Prints the first line of $1, trimmed; fails if the file is missing or that line is blank.
preference_file_value() {
    [ -f "$1" ] || return 1
    VALUE="$(tr -d '\r' < "$1" | sed -n '1s/^[[:space:]]*//;1s/[[:space:]]*$//;1p')"
    [ -n "$VALUE" ] || return 1
    printf '%s' "$VALUE"
}

# This checkout's remembered workspace, else the machine-wide one.
persisted_workspace() {
    preference_file_value "$CHECKOUT_WORKSPACE_PREFERENCE_FILE" ||
        preference_file_value "$WORKSPACE_PREFERENCE_FILE"
}

WORKSPACE_REQUESTED=""
DOCUMENT_REQUESTED=""
PRINT_WORKSPACE=0
READ_ONLY_REQUESTED=0
SERVER_ONLY=0
CHECK_INSTALL=0
SETUP_REQUESTED=0
FIRST_RUN_CONFIG="$HOME/.field4/first-run.properties"

# POSIX sh has no arrays, so "$@" is rebuilt in place: each of the original $argc
# arguments is shifted off the front, and the ones the backend should see are pushed
# onto the back. The loop runs exactly $argc times, so nothing pushed is re-read.
argc=$#
consumed=0
passthrough_seen=0
while [ "$consumed" -lt "$argc" ]; do
    arg="$1"
    shift
    consumed=$((consumed + 1))
    case "$arg" in
        -h|--help)
            usage
            exit 0
            ;;
        --print-workspace)
            PRINT_WORKSPACE=1
            ;;
        -w|--workspace)
            if [ "$consumed" -ge "$argc" ]; then
                echo "field: $arg needs a directory" >&2
                exit 2
            fi
            WORKSPACE_REQUESTED="$1"
            shift
            consumed=$((consumed + 1))
            ;;
        --workspace=*)
            WORKSPACE_REQUESTED="${arg#--workspace=}"
            ;;
        -d|--document)
            if [ "$consumed" -ge "$argc" ]; then
                echo "field: $arg needs a document" >&2
                exit 2
            fi
            DOCUMENT_REQUESTED="$1"
            shift
            consumed=$((consumed + 1))
            ;;
        --document=*)
            DOCUMENT_REQUESTED="${arg#--document=}"
            ;;
        --read-only)
            # Handled here rather than left to the -*) passthrough below, for two reasons: it
            # has to survive run_in_terminal's re-exec, which rebuilds the command line from
            # WORKSPACE_RELAUNCH_ARGS and would otherwise drop it; and the launch banner should
            # say so, because a Field that silently refuses to save is alarming if unannounced.
            READ_ONLY_REQUESTED=1
            ;;
        --server-only)
            SERVER_ONLY=1
            ;;
        --setup)
            SETUP_REQUESTED=1
            ;;
        --check-install)
            CHECK_INSTALL=1
            ;;
        --offline)
            # A launcher flag, not a backend one: it changes how Gradle is invoked, below.
            AFIELD_OFFLINE=1
            ;;
        -*)
            set -- "$@" "$arg"
            passthrough_seen=1
            ;;
        *)
            # A bare path is the workspace only while it is unambiguous: once any
            # backend argument has gone past, a bare word is more likely to be that
            # argument's value than a workspace.
            if [ -z "$WORKSPACE_REQUESTED" ] && [ "$passthrough_seen" = 0 ]; then
                WORKSPACE_REQUESTED="$arg"
            else
                set -- "$@" "$arg"
                passthrough_seen=1
            fi
            ;;
    esac
done

# A trailing slash is what tab-completing a directory leaves behind — `-d docA/` — and
# is not part of the name. Stripped before the test below, or a completed bare name
# would be read as a path and reported as naming a second workspace. The `?*/` guard
# keeps a lone `/` from being stripped to nothing.
while :; do
    case "$DOCUMENT_REQUESTED" in
        ?*/) DOCUMENT_REQUESTED="${DOCUMENT_REQUESTED%/}" ;;
        *)   break ;;
    esac
done

# A document named as a path carries its own workspace with it — a document lives one
# level below the workspace it belongs to — so that spelling is folded into the
# workspace request, which resolve_workspace_request already knows how to split. That
# is what makes `-d <path>` and a bare `<path>` naming a document agree; only a bare
# *name* still has to be looked up in the workspace, further down.
DOCUMENT_PATH_GIVEN=0
case "$DOCUMENT_REQUESTED" in
    "") ;;
    */*)
        if [ -n "$WORKSPACE_REQUESTED" ]; then
            echo "field: name the document by name, not by path, when you also name a workspace" >&2
            echo "field: (a path to a document already says which workspace it is in)" >&2
            exit 2
        fi
        WORKSPACE_REQUESTED="$DOCUMENT_REQUESTED"
        DOCUMENT_REQUESTED=""
        DOCUMENT_PATH_GIVEN=1
        ;;
esac

shell_quote() {
    printf "'%s'" "$(printf '%s' "$1" | sed "s/'/'\\\\''/g")"
}


PASSTHROUGH_RELAUNCH_ARGS=""
for backend_arg do
    PASSTHROUGH_RELAUNCH_ARGS="$PASSTHROUGH_RELAUNCH_ARGS $(shell_quote "$backend_arg")"
done

FIELD_DOCUMENT=""
WORKSPACE_WAS_A_DOCUMENT=0
if [ -n "$WORKSPACE_REQUESTED" ]; then
    resolve_workspace_request "$WORKSPACE_REQUESTED"
    WORKSPACE_ORIGIN="from the command line"
    if [ "$DOCUMENT_PATH_GIVEN" = 1 ] && [ -z "$FIELD_DOCUMENT" ]; then
        echo "field: there is no Field document at $FIELD_WORKSPACE" >&2
        echo "field: a document is a folder holding a metadata.edn — name one that exists, or leave -d off" >&2
        exit 2
    fi
    [ -n "$FIELD_DOCUMENT" ] && [ "$DOCUMENT_PATH_GIVEN" = 0 ] && WORKSPACE_WAS_A_DOCUMENT=1
    if [ ! -d "$FIELD_WORKSPACE" ]; then
        echo "field: there is no workspace directory at $FIELD_WORKSPACE" >&2
        echo "field: to start a new workspace there, create it first — mkdir -p \"$FIELD_WORKSPACE\"" >&2
        exit 2
    fi
    set -- "$@" --workspace "$FIELD_WORKSPACE"
elif FIELD_WORKSPACE="$(persisted_workspace)"; then
    if preference_file_value "$CHECKOUT_WORKSPACE_PREFERENCE_FILE" >/dev/null; then
        WORKSPACE_ORIGIN="last used by this checkout, per $CHECKOUT_WORKSPACE_PREFERENCE_FILE"
    else
        WORKSPACE_ORIGIN="last used on this machine, per $WORKSPACE_PREFERENCE_FILE (this checkout has none yet)"
    fi
else
    FIELD_WORKSPACE="$DEFAULT_WORKSPACE"
    WORKSPACE_ORIGIN="the default; nothing recorded yet"
fi

# A bare `-d <name>` is looked up in whichever workspace the block above settled on —
# including the remembered one, which is the whole point of the short spelling.
[ -n "$DOCUMENT_REQUESTED" ] && FIELD_DOCUMENT="$DOCUMENT_REQUESTED"

# Whichever spelling it arrived by, the document has to exist. The backend *creates* a
# document that does not (saving mkdirs its folder), so an unchecked typo would open an
# empty new document under that name and say nothing about it. This also catches the
# one path spelling resolve_workspace_request takes on trust — a trailing
# `/metadata.edn` is read as "the folder above me is a document" without looking.
# Checked before --print-workspace exits, so that reports a typo too.
if [ -n "$FIELD_DOCUMENT" ] && ! is_document_dir "$FIELD_WORKSPACE/$FIELD_DOCUMENT"; then
    echo "field: the workspace $FIELD_WORKSPACE has no document named $FIELD_DOCUMENT" >&2
    echo "field: its documents are its subdirectories holding a metadata.edn; the welcome page lists them" >&2
    exit 2
fi

if [ "$PRINT_WORKSPACE" = 1 ]; then
    printf '%s\n' "$FIELD_WORKSPACE"
    exit 0
fi

if [ "$WORKSPACE_WAS_A_DOCUMENT" = 1 ]; then
    echo "field: $FIELD_DOCUMENT is a document, not a workspace — using the folder that holds it" >&2
fi
echo "field: workspace $FIELD_WORKSPACE ($WORKSPACE_ORIGIN)" >&2
if [ -n "$FIELD_DOCUMENT" ]; then
    echo "field: document $FIELD_DOCUMENT — opening it directly, not the welcome page" >&2
    set -- "$@" --document "$FIELD_DOCUMENT"
fi
if [ "$READ_ONLY_REQUESTED" = 1 ]; then
    echo "field: read-only — nothing this session does will be written back to disk" >&2
    set -- "$@" --read-only
fi


# run_in_terminal re-runs this script in a fresh terminal, where the arguments
# parsed above are gone; put an explicitly requested workspace back on that inner
# command line. Left empty otherwise, so the re-run consults the same preference
# file this one just did. The document goes back as a bare name, its path already
# resolved into the workspace beside it.
WORKSPACE_RELAUNCH_ARGS=""
if [ -n "$WORKSPACE_REQUESTED" ]; then
    WORKSPACE_RELAUNCH_ARGS="--workspace $(shell_quote "$FIELD_WORKSPACE")"
fi
if [ -n "$FIELD_DOCUMENT" ]; then
    WORKSPACE_RELAUNCH_ARGS="$WORKSPACE_RELAUNCH_ARGS --document $(shell_quote "$FIELD_DOCUMENT")"
fi
if [ "$READ_ONLY_REQUESTED" = 1 ]; then
    WORKSPACE_RELAUNCH_ARGS="$WORKSPACE_RELAUNCH_ARGS --read-only"
fi
if [ "$SERVER_ONLY" = 1 ]; then
    WORKSPACE_RELAUNCH_ARGS="$WORKSPACE_RELAUNCH_ARGS --server-only"
fi
if [ "$SETUP_REQUESTED" = 1 ]; then
    WORKSPACE_RELAUNCH_ARGS="$WORKSPACE_RELAUNCH_ARGS --setup"
fi
if [ "$CHECK_INSTALL" = 1 ]; then
    WORKSPACE_RELAUNCH_ARGS="$WORKSPACE_RELAUNCH_ARGS --check-install"
fi
if [ "${AFIELD_OFFLINE:-}" = 1 ]; then
    WORKSPACE_RELAUNCH_ARGS="$WORKSPACE_RELAUNCH_ARGS --offline"
fi

python_cmd() {
    if command -v python3 >/dev/null 2>&1; then
        command -v python3
    elif command -v python >/dev/null 2>&1; then
        command -v python
    else
        printf ''
    fi
}

derive_sidecar_port() {
    if [ -n "$AFIELD_CODE_USE_SEMANTIC_SIDECAR_PORT" ]; then
        printf '%s' "$AFIELD_CODE_USE_SEMANTIC_SIDECAR_PORT"
        return
    fi
    printf '%s' "$DIR" | cksum | awk '{ print 17841 + ($1 % 1000) }'
}

sidecar_status() {
    PYTHON="$(python_cmd)"
    if [ -z "$PYTHON" ]; then
        printf 'unknown'
        return 0
    fi
    "$PYTHON" - "$1" "$DIR" <<'PY'
import json
import os
import sys
import urllib.request

url = sys.argv[1].rstrip("/")
workspace = os.path.realpath(sys.argv[2])
if url.endswith("/analyze"):
    url = url[:-len("/analyze")]
try:
    with urllib.request.urlopen(url + "/health", timeout=0.8) as response:
        payload = json.loads(response.read().decode("utf-8"))
except Exception:
    print("down")
    sys.exit(0)

reported = os.path.realpath(str(payload.get("workspaceRoot", "")))
print("ok" if reported == workspace else "wrong")
PY
}

choose_sidecar_port() {
    START_PORT="$(derive_sidecar_port)"
    OFFSET=0
    while [ "$OFFSET" -lt 25 ]; do
        SIDECAR_PORT="$((START_PORT + OFFSET))"
        URL="http://127.0.0.1:$SIDECAR_PORT"
        STATUS="$(sidecar_status "$URL")"
        if [ "$STATUS" = "ok" ] || [ "$STATUS" = "down" ] || [ "$STATUS" = "unknown" ]; then
            printf '%s' "$SIDECAR_PORT"
            return
        fi
        OFFSET="$((OFFSET + 1))"
    done
    printf '%s' "$START_PORT"
}

ensure_lfs_content() {
    # Files marked `filter=lfs` only become real content when Git LFS is installed at clone time;
    # without it Git leaves a ~130-byte text pointer in place. Nothing notices until Gradle tries to
    # read one, which surfaces ~2 minutes into :compileKotlinJvm as "zip END header not found" — a
    # message that gives no hint that the clone is the problem. Check up front, before provisioning
    # hundreds of megabytes of JDKs for a build that cannot succeed.
    [ -f .gitattributes ] || return 0
    LFS_STUBS=""
    for pattern in $( awk '/filter=lfs/ { print $1 }' .gitattributes ); do
        for candidate in $pattern; do
            [ -f "$candidate" ] || continue
            if head -c 40 "$candidate" 2>/dev/null | grep -q "git-lfs.github.com"; then
                LFS_STUBS="$LFS_STUBS  $candidate
"
            fi
        done
    done
    [ -n "$LFS_STUBS" ] || return 0
    # `--check-install` is read-only. Normal launches may restore cached objects without a network
    # request; Git LFS leaves modified files alone and a missing cache object remains a pointer.
    if [ "$CHECK_INSTALL" != 1 ] && command -v git >/dev/null 2>&1; then
        git lfs checkout >/dev/null 2>&1 || true
        remaining=""
        for candidate in $LFS_STUBS; do
            if [ -f "$candidate" ] && head -c 40 "$candidate" 2>/dev/null | grep -q "git-lfs.github.com"; then
                remaining="$remaining  $candidate
"
            fi
        done
        LFS_STUBS="$remaining"
        [ -n "$LFS_STUBS" ] || return 0
    fi
    echo "field: this clone is missing its Git LFS content — the following are pointer files, not real content:" >&2
    printf '%s' "$LFS_STUBS" >&2
    echo "field: install Git LFS, then run 'git lfs install' and 'git lfs pull' (see Requirements in README.md)" >&2
    return 1
}

check_platform() {
    FIELD_PLATFORM="$(uname -s)/$(uname -m)"
    case "$FIELD_PLATFORM" in
        Darwin/arm64|Linux/x86_64|Linux/aarch64) ;;
        Darwin/x86_64)
            echo "field: Intel macOS is not supported by the pinned GraalVM toolchain; use an Apple silicon Mac, Linux or Windows x64" >&2
            return 1 ;;
        *) echo "field: unsupported platform $FIELD_PLATFORM (see public/docs/installation.md)" >&2
           return 1 ;;
    esac
}

check_install() {
    # Fail before any large downloads, with the prerequisite and the recovery in one place.
    check_platform || return 1
    set -- curl tar gzip
    if ! command -v sha256sum >/dev/null 2>&1 && ! command -v shasum >/dev/null 2>&1; then
        echo "field: install sha256sum (Linux coreutils) or shasum (macOS) to verify toolchain downloads" >&2
        return 1
    fi
    if [ "$SERVER_ONLY" != 1 ]; then
        case "$FIELD_PLATFORM" in
            Linux/*) set -- "$@" g++ cmake make ;;
            Darwin/*) set -- "$@" xcrun
                if ! xcrun --find clang++ >/dev/null 2>&1; then
                    echo "field: install Apple's Command Line Tools: xcode-select --install" >&2
                    return 1
                fi ;;
        esac
    fi
    MISSING_TOOLS=""
    for tool do
        command -v "$tool" >/dev/null 2>&1 || MISSING_TOOLS="$MISSING_TOOLS $tool"
    done
    if [ -n "$MISSING_TOOLS" ]; then
        echo "field: missing required tools:$MISSING_TOOLS" >&2
        echo "field: Linux: install curl, build-essential (or gcc-c++ and make), and cmake; macOS: xcode-select --install" >&2
        echo "field: --server-only skips the desktop bridge compilers; see public/docs/installation.md" >&2
        return 1
    fi
    if [ "$SERVER_ONLY" != 1 ] && [ "$(uname -s)" = Linux ] && [ -z "${DISPLAY:-}${WAYLAND_DISPLAY:-}" ]; then
        echo "field: no desktop session detected (DISPLAY / WAYLAND_DISPLAY); use --server-only over SSH or run from a desktop terminal" >&2
        return 1
    fi
    echo "field: installation prerequisites OK ($FIELD_PLATFORM)" >&2
}

ensure_gradle_jvm() {
    # gradlew's JVM-wrapper preamble provisions Corretto into ~/.field4/gradle-jvm on first contact,
    # and it is not safe to run two copies of it at once: it `rm -rf`s the target directory and
    # downloads to a single fixed temp path, so concurrent gradlew processes delete each other's
    # half-extracted JDK (tar then fails with "Cannot mkdir: No such file or directory" on every
    # entry). This script starts exactly such a pair — the backgrounded sidecar gradlew below and the
    # foreground build gradlew — so on a fresh clone the two race and the build dies. Provision once,
    # serially, before either of them runs. Nothing to do once a previous run has left a .flag that
    # holds one of the JVM_URLs gradlew names: that is the same up-to-date marker gradlew itself
    # checks, so warm runs pay nothing. Any .flag is not enough — after the bootstrap JDK changes
    # (Corretto 17 → 25) the old one's flag would wave the race straight back in.
    wanted_jvm_urls=$(sed -n 's/^[[:space:]]*JVM_URL=//p' ./gradlew)
    for flag in "$HOME"/.field4/gradle-jvm/*/.flag; do
        [ -e "$flag" ] || continue
        printf '%s\n' "$wanted_jvm_urls" | grep -qxF -- "$(cat "$flag")" && return 0
    done
    if [ "${AFIELD_OFFLINE:-}" = 1 ]; then
        echo "field: offline but the build JVM is not cached; run ./field.sh once online first" >&2
        return 1
    fi
    echo "field: provisioning the build JVM (first run downloads a JDK; this happens once)…" >&2
    if ! ./gradlew --version; then
        echo "field: could not provision the build JVM — see the errors above" >&2
        return 1
    fi
}

# Gradle only picks up the provisioned toolchain when it is named on the command line (see the note in
# ensure_graalvm_toolchain), so record the flag here and have every gradlew invocation pass it. Stays
# empty when provisioning is skipped, in which case the calls below fall back to plain gradlew.
FIELD_TOOLCHAIN_ARG=""

# `--offline` (or AFIELD_OFFLINE=1) passes Gradle's --offline, which builds from the dependency cache
# and never touches the network. With every dependency pinned to a fixed version a plain build needs
# no network either once the cache is warm; this is the explicit guarantee for when it matters. It
# used to matter daily: while LWJGL was a SNAPSHOT, Gradle re-checked it every 24 hours, and offline
# that check failed — or, on a network that only looks up, spent minutes in connect timeouts.
# Keep dependencies off SNAPSHOT and dynamic versions, or that comes back.
FIELD_OFFLINE_ARG=""
FIELD_OFFLINE_DECIDED=0

# Called by field_gradlew. The backgrounded sidecar call runs in a subshell, so that caller decides
# first; otherwise the announcement would land in the sidecar's log instead of the terminal.
decide_offline() {
    [ "$FIELD_OFFLINE_DECIDED" = 1 ] && return 0
    FIELD_OFFLINE_DECIDED=1
    if [ "${AFIELD_OFFLINE:-}" = 1 ]; then
        FIELD_OFFLINE_ARG="--offline"
        echo "field: offline — Gradle will build from cached dependencies only" >&2
    fi
}

# Every build-time gradlew call goes through here, so each one gets the toolchain and offline flags.
# A leading `--nohup` runs it under nohup, for the backgrounded sidecar.
field_gradlew() {
    FIELD_GRADLEW_NOHUP=""
    if [ "$1" = "--nohup" ]; then
        FIELD_GRADLEW_NOHUP=nohup
        shift
    fi
    decide_offline
    if [ -n "$FIELD_TOOLCHAIN_ARG" ]; then set -- "$FIELD_TOOLCHAIN_ARG" "$@"; fi
    if [ "$SERVER_ONLY" = 1 ]; then set -- "-PfieldServerOnly=true" "$@"; fi
    if [ -n "$FIELD_OFFLINE_ARG" ]; then set -- "$FIELD_OFFLINE_ARG" "$@"; fi
    $FIELD_GRADLEW_NOHUP ./gradlew "$@"
}

note_toolchain() {
    # $1 is a .../bin/java; Gradle wants the JDK home, which is that path minus the /bin/java tail
    # (on macOS this correctly keeps the .../Contents/Home prefix).
    FIELD_TOOLCHAIN_ARG="-Dorg.gradle.java.installations.paths=${1%/bin/java}"
}

ensure_graalvm_toolchain() {
    # build.gradle.kts compiles against a GraalVM Community toolchain (vendor = GRAAL_VM) because the
    # polyglot/Truffle JS+WASM runtime and the JVMCI-related JVM args depend on it. Gradle can in
    # principle auto-provision that via the foojay resolver, but it asks only for "languageVersion 25"
    # and foojay hands back the *newest* matching build — currently graalvm-community-jdk-25i1-25.0.3
    # (java_version 25.1.3), whose download link is broken upstream: /redirect 301s to the GitHub
    # releases *listing page*, so Gradle saves 500KB of HTML and dies with "Cannot expand TAR"...
    # and caches that HTML, so every subsequent run fails identically. Revving Gradle does not help;
    # the bad data is in foojay. Fetch a known working build straight from the official release
    # for the launcher. Gradle builds can use other GraalVM 25 releases. Note the JDK cannot simply be
    # dropped into ~/.gradle/jdks: that is Gradle's *provisioning cache*, and it only trusts JDKs it
    # unpacked there itself, so a hand-placed tree is ignored. It has to be pointed at explicitly with
    # org.gradle.java.installations.paths, which every gradlew call below therefore passes (GRADLE_OPTS
    # does *not* carry this property through — only the command line does). That one flag serves the
    # root build and the sidecar's jvmToolchain(25) alike, with neither consulting foojay at all.
    if [ "${AFIELD_SKIP_TOOLCHAIN_PROVISION:-0}" = "1" ]; then
        return 0
    fi
    GRAAL_VERSION="$(sed -n 's/^val graalvmVersion = "\([^"]*\)".*/\1/p' build.gradle.kts | head -1)"
    if [ -z "$GRAAL_VERSION" ]; then
        echo "field: could not read graalvmVersion from build.gradle.kts" >&2
        return 1
    fi
    # The Innovation releases ship a JDK whose version differs from the Graal one (graal 25.4.4.1.1
    # carries jdk 25.0.4.1.1, in graalvm-community-jdk-25i4-25.0.4.1.1_*), so the archive's build
    # name is pinned beside graalvmVersion. It unpacks to graalvm-community-<graal version>+..., so
    # the probes below still match on GRAAL_VERSION.
    GRAAL_JDK_BUILD="$(sed -n 's/^val graalvmJdkBuild = "\([^"]*\)".*/\1/p' build.gradle.kts | head -1)"
    if [ -z "$GRAAL_JDK_BUILD" ]; then
        echo "field: could not read graalvmJdkBuild from build.gradle.kts" >&2
        return 1
    fi

    JDKS_DIR="$HOME/.field4/toolchains"
    for probe in "$JDKS_DIR"/graalvm-community-*"$GRAAL_VERSION"*/bin/java \
                 "$JDKS_DIR"/graalvm-community-*"$GRAAL_VERSION"*/Contents/Home/bin/java; do
        [ -x "$probe" ] && { note_toolchain "$probe"; return 0; }
    done

    # Reuse a compatible JDK Gradle already downloaded before fetching the fallback.
    FIELD_GRADLE_JDKS="${GRADLE_USER_HOME:-$HOME/.gradle}/jdks"
    for probe in "${JAVA_HOME:+$JAVA_HOME/bin/java}" \
                 "$FIELD_GRADLE_JDKS"/*/bin/java \
                 "$FIELD_GRADLE_JDKS"/*/Contents/Home/bin/java; do
        [ -x "$probe" ] || continue
        graal_release="${probe%/bin/java}/release"
        if grep -Eq '^JAVA_VERSION="25([."]|$)' "$graal_release" 2>/dev/null &&
           grep -q '^GRAALVM_VERSION=' "$graal_release"; then
            note_toolchain "$probe"
            return 0
        fi
    done

    case "$( uname -s )" in
        Darwin) GRAAL_OS=macos ;;
        Linux)  GRAAL_OS=linux ;;
        *)      echo "field: no GraalVM build known for $( uname -s ); install JDK $GRAAL_VERSION manually" >&2
                return 1 ;;
    esac
    case "$( uname -m )" in
        x86_64|amd64)  GRAAL_ARCH=x64 ;;
        arm64|aarch64) GRAAL_ARCH=aarch64 ;;
        *)             echo "field: no GraalVM build known for $( uname -m ); install JDK $GRAAL_VERSION manually" >&2
                       return 1 ;;
    esac
    if [ "${AFIELD_OFFLINE:-}" = 1 ]; then
        echo "field: offline but GraalVM $GRAAL_VERSION is not cached; run ./field.sh once online first" >&2
        return 1
    fi
    GRAAL_URL="https://github.com/graalvm/graalvm-ce-builds/releases/download/graal-${GRAAL_VERSION}/graalvm-community-jdk-${GRAAL_JDK_BUILD}_${GRAAL_OS}-${GRAAL_ARCH}_bin.tar.gz"

    echo "field: provisioning the GraalVM $GRAAL_VERSION toolchain (~320MB; this happens once)…" >&2
    mkdir -p "$JDKS_DIR"
    # Stage into a private directory and move the finished JDK into place, so an interrupted or
    # corrupt download never leaves a half-extracted tree for the probe above to accept next run.
    GRAAL_TMP="$JDKS_DIR/.field-graalvm-staging-$$"
    rm -rf "$GRAAL_TMP"
    mkdir -p "$GRAAL_TMP"
    if ! curl -fL --retry 3 --connect-timeout 20 --progress-bar --output "$GRAAL_TMP/graalvm.tar.gz" "$GRAAL_URL"; then
        rm -rf "$GRAAL_TMP"
        echo "field: could not download $GRAAL_URL" >&2
        return 1
    fi
    if ! curl -fLsS --retry 3 --connect-timeout 20 --output "$GRAAL_TMP/checksum" "$GRAAL_URL.sha256"; then
        rm -rf "$GRAAL_TMP"
        echo "field: could not download the GraalVM checksum" >&2
        return 1
    fi
    EXPECTED_SHA="$(awk '{print $1}' "$GRAAL_TMP/checksum")"
    if command -v sha256sum >/dev/null 2>&1; then
        ACTUAL_SHA="$(sha256sum "$GRAAL_TMP/graalvm.tar.gz" | awk '{print $1}')"
    else
        ACTUAL_SHA="$(shasum -a 256 "$GRAAL_TMP/graalvm.tar.gz" | awk '{print $1}')"
    fi
    if [ "${#EXPECTED_SHA}" != 64 ] || [ "$ACTUAL_SHA" != "$EXPECTED_SHA" ]; then
        rm -rf "$GRAAL_TMP"
        echo "field: GraalVM checksum mismatch; download discarded, re-run when the connection is reliable" >&2
        return 1
    fi
    # The failure that motivates this whole function is an HTML page saved under a .tar.gz name, so
    # check that what arrived is actually an intact gzip stream before trusting it.
    if ! gzip -t "$GRAAL_TMP/graalvm.tar.gz" 2>/dev/null; then
        rm -rf "$GRAAL_TMP"
        echo "field: $GRAAL_URL did not return a valid archive (an error page?) — install JDK $GRAAL_VERSION manually" >&2
        return 1
    fi
    if ! tar -xzf "$GRAAL_TMP/graalvm.tar.gz" -C "$GRAAL_TMP"; then
        rm -rf "$GRAAL_TMP"
        echo "field: could not unpack the GraalVM toolchain" >&2
        return 1
    fi
    rm -f "$GRAAL_TMP/graalvm.tar.gz" "$GRAAL_TMP/checksum"
    GRAAL_UNPACKED=""
    for entry in "$GRAAL_TMP"/*/; do
        [ -d "$entry" ] && GRAAL_UNPACKED="${entry%/}"
    done
    if [ -z "$GRAAL_UNPACKED" ]; then
        rm -rf "$GRAAL_TMP"
        echo "field: the GraalVM archive did not contain a JDK directory" >&2
        return 1
    fi
    mv "$GRAAL_UNPACKED" "$JDKS_DIR/$( basename "$GRAAL_UNPACKED" )"
    rm -rf "$GRAAL_TMP"

    for probe in "$JDKS_DIR"/graalvm-community-*"$GRAAL_VERSION"*/bin/java \
                 "$JDKS_DIR"/graalvm-community-*"$GRAAL_VERSION"*/Contents/Home/bin/java; do
        [ -x "$probe" ] && { note_toolchain "$probe"; return 0; }
    done
    echo "field: provisioned GraalVM $GRAAL_VERSION but found no bin/java under $JDKS_DIR" >&2
    return 1
}

ensure_semantic_sidecar() {
    if [ "$AFIELD_CODE_USE_SEMANTIC_SIDECAR" = "off" ] || [ "$AFIELD_CODE_USE_SEMANTIC_SIDECAR" = "false" ]; then
        return
    fi
    if [ ! -d "$DIR/tools/code-use-semantic-sidecar" ]; then
        return
    fi

    if [ -n "$AFIELD_CODE_USE_SEMANTIC_SIDECAR_URL" ]; then
        STATUS="$(sidecar_status "$AFIELD_CODE_USE_SEMANTIC_SIDECAR_URL")"
        if [ "$STATUS" = "ok" ]; then
            return
        fi
        echo "Configured code-use semantic sidecar is $STATUS for this checkout; starting a checkout-local sidecar."
    fi

    SIDECAR_PORT="$(choose_sidecar_port)"
    URL="http://127.0.0.1:$SIDECAR_PORT"
    STATUS="$(sidecar_status "$URL")"
    export AFIELD_CODE_USE_SEMANTIC_SIDECAR_URL="$URL"

    if [ "$STATUS" = "ok" ]; then
        echo "Using code-use semantic sidecar at $URL"
        return
    fi

    LOG_DIR="$DIR/build/code-use-semantic-sidecar"
    LOG_FILE="$LOG_DIR/sidecar-launcher.log"
    mkdir -p "$LOG_DIR"
    echo "Starting code-use semantic sidecar at $URL for $DIR"
    echo "Sidecar log: $LOG_FILE"
    decide_offline
    field_gradlew --nohup -p tools/code-use-semantic-sidecar run --args="--port $SIDECAR_PORT --workspace \"$DIR\"" >> "$LOG_FILE" 2>&1 < /dev/null &
}

build_field() {
    # Always build before launching so a fresh clone (and every edit-and-relaunch) actually runs
    # current code. `jvmJar` is the one target that does it all: it compiles Kotlin/JVM, runs the JS
    # webpack (jsBrowserDevelopmentWebpack), and bundles afield.mjs into the served static/ resources.
    # `dumpFieldLaunch` then writes the java+classpath+electron launch spec. Both are incremental, so
    # this is a quick up-to-date check once built. Set AFIELD_SKIP_BUILD=1 to skip when you know the
    # build is current. Gradle output is shown (not -q): the first build compiles the whole project.
    if [ "${AFIELD_SKIP_BUILD:-0}" = "1" ] && [ -f build/field-launch/args ]; then
        echo "field: AFIELD_SKIP_BUILD=1 — skipping build" >&2
        return 0
    fi
    echo "field: building (JVM + JS; the first run downloads dependencies and compiles everything)…" >&2
    BUILD_OK=0
    field_gradlew jvmJar dumpFieldLaunch || BUILD_OK=1
    if [ "$BUILD_OK" != "0" ]; then
        echo "field: BUILD FAILED — fix the errors above, then re-run ./field.sh" >&2
        if [ -n "$FIELD_OFFLINE_ARG" ]; then
            echo "field: (built --offline: a dependency that was never downloaded cannot be resolved until you are back online)" >&2
        fi
        return 1
    fi
}

launch_electron_when_ready() {
    # Background helper: wait for the backend to serve, then open the Electron shell against it.
    ELECTRON_BIN="$(cat build/field-launch/electron 2>/dev/null || true)"
    { [ -n "$ELECTRON_BIN" ] && [ -x "$ELECTRON_BIN" ]; } || return 0
    i=0
    READY=0
    while [ "$i" -lt 480 ]; do   # ~120s
        if command -v curl >/dev/null 2>&1; then
            case "$(curl -sk --max-time 2 "https://localhost:$PORT/health" 2>/dev/null)" in ok) READY=1; break ;; esac
        else
            [ "$i" -ge 20 ] && { READY=1; break; }
        fi
        kill -0 "$BACKEND_PID" 2>/dev/null || return 1
        sleep 0.25
        i=$((i + 1))
    done
    if [ "$READY" != 1 ]; then
        echo "field: the server did not become ready; see its startup errors above" >&2
        return 1
    fi
    APP_URL=""
    command -v curl >/dev/null 2>&1 && APP_URL="$(curl -sk --max-time 2 "https://localhost:$PORT/app-url" 2>/dev/null || true)"
    [ -n "$APP_URL" ] || APP_URL="https://localhost:$PORT/index.html"
    set --   # collect per-OS electron args (may be empty)
    if [ -f build/field-launch/electron-args ]; then
        while IFS= read -r earg; do [ -n "$earg" ] && set -- "$@" "$earg"; done < build/field-launch/electron-args
    fi
    if [ "${ELECTRON_NAMESPACE_SANDBOX:-0}" = 1 ]; then
        set -- "$@" --disable-setuid-sandbox
    fi
    CDP_PORT="${FIELD_ELECTRON_CDP_PORT:-$((PORT + 20000))}"
    if [ "$CDP_PORT" != off ]; then
        case "$CDP_PORT" in
            ''|*[!0-9]*) echo "field: invalid FIELD_ELECTRON_CDP_PORT: $CDP_PORT" >&2; return 1 ;;
        esac
        if [ "$CDP_PORT" -lt 1 ] || [ "$CDP_PORT" -gt 65535 ]; then
            echo "field: Electron debugging port is out of range: $CDP_PORT" >&2
            return 1
        fi
        set -- "$@" "--remote-debugging-address=127.0.0.1" "--remote-debugging-port=$CDP_PORT"
    fi
    cd "$(cat build/field-launch/electron-dir)" || return 1
    APP_URL="$APP_URL" WITH_DEVTOOLS="${WITH_DEVTOOLS:-0}" exec "$ELECTRON_BIN" "$@" .
}

electron_launcher_available() {
    ELECTRON_PROBE="$(cat build/field-launch/electron 2>/dev/null || true)"
    [ -n "$ELECTRON_PROBE" ] && [ -x "$ELECTRON_PROBE" ]
}

electron_sandbox_helper_ready() {
    [ -f "$1" ] && [ -x "$1" ] && [ "$(stat -Lc '%u:%a' -- "$1" 2>/dev/null)" = 0:4755 ]
}

prepare_linux_electron() {
    ELECTRON_NAMESPACE_SANDBOX=0
    ELECTRON_PROBE="$(cat build/field-launch/electron)"
    if command -v ldd >/dev/null 2>&1; then
        ELECTRON_MISSING="$(ldd "$ELECTRON_PROBE" 2>&1 | grep 'not found' || true)"
        if [ -n "$ELECTRON_MISSING" ]; then
            echo "field: Electron is missing desktop libraries:" >&2
            printf '%s\n' "$ELECTRON_MISSING" >&2
            echo "field: see Linux prerequisites in public/docs/installation.md, or use --server-only" >&2
            return 1
        fi
    fi

    ELECTRON_SANDBOX="${CHROME_DEVEL_SANDBOX:-${ELECTRON_PROBE%/*}/chrome-sandbox}"
    electron_sandbox_helper_ready "$ELECTRON_SANDBOX" && return 0
    if command -v unshare >/dev/null 2>&1 && unshare -Ur true 2>/dev/null; then
        # Disable only the setuid helper. Chromium still requires its namespace sandbox.
        ELECTRON_NAMESPACE_SANDBOX=1
        return 0
    fi

    echo "field: Electron needs a Linux sandbox. The user namespace probe failed and the sandbox helper is unavailable or needs root ownership and mode 4755." >&2
    printf 'field: sandbox helper: %s\n' "$ELECTRON_SANDBOX" >&2
    # The helper is downloaded by the first build. Ask here, before starting the server,
    # and only offer to configure the helper shipped with this Electron installation.
    if [ -t 0 ] && [ -z "${CHROME_DEVEL_SANDBOX:-}" ] &&
        [ -f "$ELECTRON_SANDBOX" ] && [ ! -L "$ELECTRON_SANDBOX" ] &&
        command -v sudo >/dev/null 2>&1; then
        printf 'Configure this helper with sudo (root ownership and setuid mode)? [y/N] ' >&2
        read -r FIELD_SANDBOX_ANSWER || FIELD_SANDBOX_ANSWER=
        case "$FIELD_SANDBOX_ANSWER" in
            y|Y|yes|YES)
                if sudo chown root:root -- "$ELECTRON_SANDBOX" &&
                    sudo chmod 4755 -- "$ELECTRON_SANDBOX" &&
                    electron_sandbox_helper_ready "$ELECTRON_SANDBOX"; then
                    return 0
                fi
                echo "field: could not configure the Electron sandbox helper" >&2
                ;;
        esac
    fi
    echo "field: rerun ./field.sh --server-only to use Field in your browser, or ask your administrator to configure the Electron sandbox" >&2
    return 1
}

run_first_run_setup() {
    # A separate Kotlin/JVM application on the wrapper's JDK: it builds without the Field compiler fork or GPU code.
    check_platform || return 1
    ensure_gradle_jvm || return 1
    echo "field: preparing the small welcome tool (separate from the Field build)…" >&2
    field_gradlew -p tools/first-run prepareFirstRun || return 1
    SETUP_JAVA="$(cat tools/first-run/build/launch/java)"
    set -- --root "$DIR" --config "$FIRST_RUN_CONFIG" --interactive
    [ "$SERVER_ONLY" = 1 ] && set -- "$@" --server-only
    "$SETUP_JAVA" "@tools/first-run/build/launch/args" "$@"
}

run_field() {
    if [ "$SETUP_REQUESTED" = 1 ]; then
        run_first_run_setup
        return $?
    fi
    if [ "$CHECK_INSTALL" != 1 ] && [ "${AFIELD_FIRST_RUN:-}" != skip ] && [ -t 0 ] &&
        ! grep -q '^completed=true' "$FIRST_RUN_CONFIG" 2>/dev/null; then
        run_first_run_setup || return 1
    fi
    if [ "$SERVER_ONLY" != 1 ] && grep -q '^launchMode=server-only' "$FIRST_RUN_CONFIG" 2>/dev/null; then
        SERVER_ONLY=1
        echo "field: using browser/server mode selected in --setup" >&2
    fi
    ensure_lfs_content || exit 1
    # Tests and an explicitly skipped build can use a pre-existing launch spec without compilers.
    if [ "$CHECK_INSTALL" = 1 ] || [ "${AFIELD_SKIP_BUILD:-0}" != 1 ]; then
        check_install || exit 1
    fi
    [ "$CHECK_INSTALL" = 1 ] && return 0
    PORT="${PORT:-9092}"; export PORT
    case "$(curl -sk --max-time 1 "https://localhost:$PORT/health" 2>/dev/null)" in
        ok) echo "field: another Field is already listening on port $PORT; close it or set PORT to a free port" >&2
            return 1 ;;
    esac
    ensure_gradle_jvm || exit 1
    ensure_graalvm_toolchain || exit 1
    build_field || exit 1
    if [ "$SERVER_ONLY" != 1 ] && [ "$(uname -s)" = Linux ] && electron_launcher_available; then
        prepare_linux_electron || return 1
    fi
    ensure_semantic_sidecar

    PORT="${PORT:-9092}"; export PORT
    export AFIELD_PORT_FALLBACK_COUNT="${AFIELD_PORT_FALLBACK_COUNT:-1}"

    # Snapshot the terminal's exact settings BEFORE the JVM (Mordant) flips it into raw/alt mode, so on
    # exit we can put back precisely what the user had — not a forced canonical default. `stty -g` emits
    # a machine-readable dump that `stty <dump>` restores verbatim; that's strictly better than `stty
    # sane`, which resets erase/kill/flow-control/etc. to hard-coded values the user may not use.
    # The `2>/dev/null` has to be on a group rather than on `stty` itself: with no controlling
    # terminal (an agent's shell tool, a launchd job, `< /dev/null`) it is the *redirection* that
    # fails, and the shell reports that in its own voice — "field.sh: line 492: /dev/tty: Device not
    # configured" on bash, "cannot open /dev/tty" on dash, "run_field:14: device not configured" on
    # zsh — so a redirection on stty catches nothing. Suppressing it inside the group covers all five
    # shells this script has to satisfy (see tools/test_field_sh_launcher.py).
    SAVED_STTY="$( { stty -g </dev/tty; } 2>/dev/null || true )"

    JAVA_BIN="$(cat build/field-launch/java)"
    # Backend in the background but still attached to THIS terminal — including stdin, so terminal-size
    # detection (Mordant runs `stty`, which reads stdin) sees the real rows/cols and the scroll region
    # uses the whole window. This script runs without job control, so the backgrounded backend stays in
    # the foreground process group and can hold the tty without SIGTTIN. fd 1 stays the tty -> the pinned
    # console renders. The Electron shell (a GUI, no tty needed) runs alongside; that's how they coexist.
    "$JAVA_BIN" "@build/field-launch/args" "$@" &
    BACKEND_PID=$!

    # Ctrl-C / TERM stop both; and if either exits on its own, stop the other. On EXIT, guarantee the
    # terminal is usable again (restore stty, mouse off, drop the scroll region) even if the backend was
    # hard-killed and its JVM shutdown hook never ran. We deliberately do NOT touch the alternate screen
    # buffer: the console runs in the primary buffer, so the final frame — pinned header + the tail of the
    # scrolling log — stays in scrollback on exit instead of being wiped. Emitting these outside a scroll
    # region / with mouse tracking already off is a harmless no-op.
    restore_terminal() {
        [ -t 1 ] || return 0
        if [ -n "$SAVED_STTY" ]; then
            stty "$SAVED_STTY" </dev/tty 2>/dev/null            # put back the exact pre-launch settings
        else
            stty sane </dev/tty 2>/dev/null                     # fallback: no snapshot -> canonical reset
        fi
        printf '\033[?1000l\033[?1006l\033[r' 2>/dev/null       # mouse off, drop scroll region
    }
    trap 'restore_terminal' EXIT

    # A server-only launch is valid (and is what a checkout without the optional Electron bundle
    # asks for). The old unconditional helper returned immediately when Electron was absent; the
    # monitor below then killed the backend before it had necessarily executed at all. Wait for the
    # backend directly in this mode instead of treating "no GUI process" as a GUI crash.
    if [ "$SERVER_ONLY" = 1 ] || ! electron_launcher_available; then
        trap 'kill "$BACKEND_PID" 2>/dev/null' INT TERM
        wait "$BACKEND_PID"
        return $?
    fi

    launch_electron_when_ready &
    ELECTRON_PID=$!
    trap 'kill "$BACKEND_PID" "$ELECTRON_PID" 2>/dev/null' INT TERM
    while kill -0 "$BACKEND_PID" 2>/dev/null && kill -0 "$ELECTRON_PID" 2>/dev/null; do
        sleep 0.5
    done
    if kill -0 "$BACKEND_PID" 2>/dev/null; then
        # Electron closed or failed. Preserve its verdict; SIGTERM gives the JVM time to save.
        wait "$ELECTRON_PID"
        FIELD_STATUS=$?
        if [ "$FIELD_STATUS" -ne 0 ]; then
            printf 'field: Electron exited with status %s. See its errors above, or use --server-only.\n' "$FIELD_STATUS" >&2
        fi
        kill "$BACKEND_PID" 2>/dev/null
        wait "$BACKEND_PID" 2>/dev/null
    else
        wait "$BACKEND_PID"
        FIELD_STATUS=$?
        kill "$ELECTRON_PID" 2>/dev/null
        wait "$ELECTRON_PID" 2>/dev/null
    fi
    return "$FIELD_STATUS"
}

WORKSPACE_RELAUNCH_ARGS="$WORKSPACE_RELAUNCH_ARGS$PASSTHROUGH_RELAUNCH_ARGS"

# Function to run Field4 in a new terminal
run_in_terminal() {
    # No `local` here: this script is #!/bin/sh, and `local` is not in POSIX. ksh93 has no such
    # builtin and prints "field.sh: line NNN: local: not found" on every double-click launch.

    # Try different terminal emulators in order of preference
    if command -v gnome-terminal >/dev/null 2>&1; then
        gnome-terminal -- bash -c "cd $(shell_quote "$DIR") && AFIELD_FIELD_SH_NO_TERMINAL=1 ./field.sh $WORKSPACE_RELAUNCH_ARGS; echo ''; echo 'Press Enter to close...'; read"
    elif command -v konsole >/dev/null 2>&1; then
        konsole --hold -e bash -c "cd $(shell_quote "$DIR") && AFIELD_FIELD_SH_NO_TERMINAL=1 ./field.sh $WORKSPACE_RELAUNCH_ARGS"
    elif command -v xterm >/dev/null 2>&1; then
        xterm -hold -e bash -c "cd $(shell_quote "$DIR") && AFIELD_FIELD_SH_NO_TERMINAL=1 ./field.sh $WORKSPACE_RELAUNCH_ARGS"
    elif command -v x-terminal-emulator >/dev/null 2>&1; then
        x-terminal-emulator -e bash -c "cd $(shell_quote "$DIR") && AFIELD_FIELD_SH_NO_TERMINAL=1 ./field.sh $WORKSPACE_RELAUNCH_ARGS; read -p 'Press Enter to close...'"
    else
        # No terminal found, try to run directly (may not show output). "$@" matters here and used
        # not to be passed: none of the four emulators above exists on macOS, so this *is* the
        # macOS no-tty path, and without the arguments the script printed "field: workspace X (from
        # the command line)" and then launched a backend with no --workspace at all — which opened
        # whatever ~/.afield/last-workspace.txt happened to say. Announcing one workspace and
        # opening another is the exact confusion --print-workspace was added to end.
        run_field "$@"
    fi
}

# A coding agent's shell tool has no tty on stdin either, so it looks just like a Finder/Explorer
# double-click to the check below — without this, run_in_terminal pops a detached GUI terminal
# window that the agent can neither read nor close. Sense known agent CLIs (env vars they set on
# their own subprocesses) and treat that the same as AFIELD_FIELD_SH_NO_TERMINAL=1. Best-effort:
# CLAUDECODE/CLAUDE_CODE_ENTRYPOINT are documented Claude Code markers; the CODEX_SANDBOX* vars are
# undocumented internals Codex sets only when it happens to sandbox the command, so this won't catch
# every Codex invocation — see AGENTS.md.
running_under_coding_agent() {
    [ -n "$CLAUDECODE" ] && return 0
    [ -n "$CLAUDE_CODE_ENTRYPOINT" ] && return 0
    [ -n "$CODEX_SANDBOX" ] && return 0
    [ -n "$CODEX_SANDBOX_NETWORK_DISABLED" ] && return 0
    return 1
}

# Check if we're running in a terminal
if [ "$SETUP_REQUESTED" = 1 ] || [ "$CHECK_INSTALL" = 1 ] || [ "$SERVER_ONLY" = 1 ] || [ -t 0 ] || [ "$AFIELD_FIELD_SH_NO_TERMINAL" = "1" ] || running_under_coding_agent; then
    # Running in a terminal (or a coding agent's shell tool), just execute
    run_field "$@"
else
    # Not in a terminal (likely double-clicked), open one
    run_in_terminal "$@"
fi
