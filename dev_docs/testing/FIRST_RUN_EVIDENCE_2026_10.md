# First-run and first-contact evidence: October 2026

This is a historical account, not current installation instructions or proof that a present-day
release passes. Use [installation](../../public/docs/installation.md) and
[testing strategy](TESTING_STRATEGY.md) for current guidance. The original, more detailed reports
are available at `369df6e11bf3` in Git:

```bash
git show 369df6e11bf3:dev_docs/testing/FIRST_RUN_RELEASE_AUDIT.md
git show 369df6e11bf3:dev_docs/testing/FIRST_RUN_OPTIONAL_AUDIT.md
git show 369df6e11bf3:dev_docs/testing/FIRST_CONTACT_DELIVERY.md
```

## What was observed

A 2026-10-04 local Linux audit used CachyOS x86-64, KDE and NVIDIA/AMD graphics in a checkout
whose path contained spaces. Build directories were empty but dependency and JDK caches were warm.
It exercised the real server-only and Electron launchers, browser assets, default loopback and
cross-site protections, a live box, the same-origin Monaco diagnostics worker, and the canonical
Vulkan triangle. One native graphics smoke was not a qualification of all drivers or features.

The first-contact check opened copies of `first-steps` and `first-graphics`, ran their stored code,
edited and reopened the drawing, and visually inspected the real renderer capture. The walkthrough
capture used the real Monaco editor and output; its key overlay showed the launch gesture. These
were developer-led checks, not unaided participant trials. The separate
[trial protocol and evidence ledger](FIRST_CONTACT_TRIALS.md) distinguishes those categories.

After Windows fixes, hosted **server-only** source launch passed on Windows Server 2025 x64 and
macOS arm64 ([run 37281461833](https://github.com/OpenEndedGroup/Field4/actions/runs/37281461833)),
and Ubuntu x86-64 ([run 37284801723](https://github.com/OpenEndedGroup/Field4/actions/runs/37284801723)).
They exercised startup, workspace identity, browser assets, starter copies and default cross-site
refusal. They did not qualify Electron desktop, native GPU behavior, or unaided human installation.
The Linux run used a reduced-heap, single-worker CI profile after two runner shutdowns; those
shutdowns did not establish a cause. Download traffic was not measured.

## Failures and boundaries retained

The Windows checks found illegal `|` in generated class filenames, PowerShell mixing native build
output into a Boolean return value, and an extraction pattern missing a versioned ARPACK DLL. The
reports document the respective repairs and tests. An earlier Windows run hit a Gradle download
HTTP 500; that was infrastructure failure, not a successful Field run.

The optional-feature audit exercised a real Linux TetGen build and menu paths with isolated setup
preferences. It did not execute each optional dependency or the Windows/macOS setup flows. Setup
checks could report prerequisites and artifacts without proving library loading, service startup,
GPU rendering or inference. Its inventory counts and package plans were snapshots of that build.

The release audit identified further checks before public availability, including anonymous clone
access, LFS bandwidth, desktop checks on Windows/macOS, hardware requirements and actual unaided
trials. It predated the hosted results above. Check the current release process and evidence before
interpreting any item as still open or as completed; the original report's pinned toolchain and
platform claims have since changed.
