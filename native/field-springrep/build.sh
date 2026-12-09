#!/bin/sh
# Rebuilds the vendored field_springrep.wasm. Needs rustup (the toolchain file pins 1.99.0 and the
# wasm32-wasip1 target; Homebrew's cargo ignores that pin, so put ~/.cargo/bin first on PATH) and
# network access for the pinned springrep revision.
#
# Field builds springrep at the revision below with each patches/*.patch applied in order: fixes
# Field needs before springrep has them. The patched tree is target/springrep, which Cargo.toml
# points at. When springrep takes a fix, move `rev` past it and delete its patch.
set -eu
rev=0a296750f4d19a88a213c894fc3bbc2990888b6b
here=$(cd "$(dirname "$0")" && pwd)
cd "$here"
src="$here/target/springrep"
if [ ! -d "$src/.git" ]; then
  mkdir -p "$src"
  git -C "$src" init -q
  git -C "$src" remote add origin https://github.com/springcraft-ai/springrep
fi
git -C "$src" cat-file -e "$rev^{commit}" 2>/dev/null || git -C "$src" fetch -q --depth 1 origin "$rev"
git -C "$src" checkout -q --force --detach "$rev"
git -C "$src" clean -q -f -d -x -e /target/
for p in "$here"/patches/*.patch; do
  git -C "$src" apply "$p"
done
cargo build --release --target wasm32-wasip1
out="$here/../../src/jvmMain/resources/springrep"
mkdir -p "$out"
cp target/wasm32-wasip1/release/field_springrep.wasm "$out/field_springrep.wasm"
ls -l "$out/field_springrep.wasm"
