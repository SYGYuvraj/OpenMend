# OpenMend 1.0.1 build status

- SwapPlanner self-test: 7 checks passed.
- Gradle/Loom build: NOT completed. The build environment could not download the Fabric plugin,
  so the Minecraft-facing code has not been compiled and no jar is included.
- In-game behaviour: untested.

Build: push this branch and download the jar from the Actions run or the Releases page.

## Changes
- Silent (default), Direct and Visible swap modes; at most one mod action per client tick.
- XP planner with Level, Lowest-first and Even distribution.
- Per-server speed profiles and optional auto-slow.
- Attack restores armor and pauses; resumes on a throw after an adjustable delay.
- Idle re-equip (1.5-2 s); pauses if inventory space is short.
- Plainer settings screen and HUD; new speed keybind.
- Removed old options: only-after-mend, auto re-equip, hold-XP, combat safety.
- Fixed 1.0.0 compile errors found by reading: missing HUD import, outdated mouse handler signatures.
