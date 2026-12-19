#!/bin/zsh -l
# Scheduled worktree reap. Runs main's copies of tools/preview_server.py (stops registered preview
# servers and demo Fields older than 16 h) and tools/reap_merged_worktrees.py: the standard reap, then
# --clean-builds on trees idle for 3 h or more. Once a day (the 04:20 run) it then appends a footprint
# line to ~/.afield/routines/reap-worktrees/footprint.jsonl (tools/disk_footprint.py). The reaper's own guards (live cwd, dirty, ignored
# work, .reaper-keep, protected branches) apply unchanged.
#
# Main's copies, read with `git show`, not the files in whatever branch this checkout has out: a
# deleting tool runs the reviewed version only. Output goes to stdout; `tools/routines.py run`
# keeps it in ~/.afield/routines/reap-worktrees/. FIELD_REPO overrides the checkout.
#
# Every step runs `python3 -u` and is stamped with the clock time and how long it took: Python
# block-buffers stdout into a file, so the reaper's per-worktree lines used to land all at once
# when it exited, and a slow step (82 silent minutes on 2026-12-03) looked like a hang.
set -u
script_dir=${0:A:h}
repo=${FIELD_REPO:-$(git -C $script_dir rev-parse --path-format=absolute --git-common-dir 2>/dev/null)}
repo=${repo%/.git}
[ -d "$repo" ] || repo=${script_dir:h:h}
free() { df -h "$repo" | awk 'NR==2{print $4}'; }
step_start=$SECONDS
say() { echo "== $(date +%H:%M:%S) $*"; }
step() { say "$*"; step_start=$SECONDS; }
done_step() { say "exit $1 after $(( SECONDS - step_start )) s"; }
script=$(mktemp -t reap_main).py
trap 'rm -f $script $script.preview $script.daemon' EXIT

echo "== $(date) start; free: $(free)"
git -C $repo show refs/heads/main:tools/reap_merged_worktrees.py > $script || { echo "cannot read main's reaper"; exit 1; }
if git -C $repo show refs/heads/main:tools/preview_server.py > $script.preview 2>/dev/null; then
  step "preview_server stop --older-than-hours 16"
  python3 -u $script.preview stop --older-than-hours 16
  done_step $?
fi
step "reap --apply"
python3 -u $script --repo $repo --apply
done_step $?
step "--clean-builds --min-idle-hours 3 --apply"
python3 -u $script --repo $repo --clean-builds --min-idle-hours 3 --apply
done_step $?
if git -C $repo show refs/heads/main:tools/prune_gradle_daemon_logs.py > $script.daemon 2>/dev/null; then
  step "prune dead Gradle daemon logs older than 14 days"
  python3 -u $script.daemon --older-than-days 14 --apply
  done_step $?
fi
# Once a day, after the reap, so the ledger shows what the reaper left: private bytes per worktree
# location and du of the big caches (tools/disk_footprint.py; ~8 s a worktree, too slow for every run).
# The checkout's copy, not main's via `git show`: it only measures, and it imports cow_clone beside it.
if [ "$(date +%H)" = "${REAP_FOOTPRINT_HOUR:-04}" ] && [ -f "$repo/tools/disk_footprint.py" ]; then
  step "disk footprint (daily)"
  python3 -u "$repo/tools/disk_footprint.py" --repo $repo
  done_step $?
fi
say "all steps took $(( SECONDS / 60 )) min"
echo "== $(date) done; free: $(free)"  # ROUTINE.md's verdict: reads this line
echo "== routine health audit"
python3 -u "$repo/tools/routines.py" audit --notify || true
