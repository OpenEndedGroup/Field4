#!/bin/sh
# Rebuilds the vendored field_springrep.wasm. Needs rustup (the toolchain file pins 1.99.0 and the
# wasm32-unknown-unknown target) and network access for the pinned springrep revision.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
cd "$here"
cargo build --release --target wasm32-unknown-unknown
out="$here/../../src/jvmMain/resources/springrep"
mkdir -p "$out"
cp target/wasm32-unknown-unknown/release/field_springrep.wasm "$out/field_springrep.wasm"
ls -l "$out/field_springrep.wasm"
