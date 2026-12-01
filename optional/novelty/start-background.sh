#!/usr/bin/env bash
# Start (or restart) the explorer and the feature worker detached, bound to localhost, and wait until the
# explorer answers /api/health. Reach them from another machine through an SSH tunnel, e.g.
#   ssh -f -N -L 8078:127.0.0.1:8077 -L 8765:127.0.0.1:8765 marc@a0
# NOVELTY_PORT, NOVELTY_WORKER_PORT and NOVELTY_DATA are honoured; `--no-worker` starts the explorer alone.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p logs
port="${NOVELTY_PORT:-8077}"
wport="${NOVELTY_WORKER_PORT:-8765}"
whats="serve worker"
[ "${1:-}" = "--no-worker" ] && whats="serve"
for what in serve worker; do
  pkill -f "novelty $what" 2>/dev/null || true
done
# a server with a browser page connected can take a while to shut down; wait for it, then insist
for _ in $(seq 1 20); do
  pgrep -f "novelty (serve|worker)" >/dev/null || break
  sleep 0.5
done
pkill -9 -f "novelty (serve|worker)" 2>/dev/null || true
sleep 0.5
detach() { if command -v setsid >/dev/null; then setsid nohup "$@"; else nohup "$@"; fi; }
for what in $whats; do
  if [ "$what" = serve ]; then p="$port"; else p="$wport"; fi
  detach .venv/bin/novelty "$what" --host 127.0.0.1 --port "$p" > "logs/$what.log" 2>&1 < /dev/null &
done
for _ in $(seq 1 120); do
  if curl -fsS "http://127.0.0.1:$port/api/health" >/dev/null 2>&1; then
    echo "novelty :$port$([ "$whats" = serve ] || echo "  worker :$wport")  logs in $(pwd)/logs"
    exit 0
  fi
  sleep 0.5
done
echo "novelty did not answer on :$port within a minute; see $(pwd)/logs/serve.log" >&2
exit 1
