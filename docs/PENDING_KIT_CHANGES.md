# Changes not yet in the recovery kit

Fold these into the recovery kit at its next update, then delete this file. Base commit: `457c212`.

## Owner decisions (2026-12-26)
- Remove the previous database version after successful post-restart validation, when idle.
- Calculate required storage dynamically, including a safety margin.
- Keep the 50-step Undo limit.
- Keep confirmations for restricted and discouraged paths.

## Changes (build and phone result: not yet reported)
- Old version is now removed when a hike ends or planning closes, without another restart (`validated` in `InstallState`).
- Required space = file size + the larger of 100 MB or a tenth of the size (Claude's figures). Replaces the fixed 256 MB margin.
- Fixed: after more than 50 changes, the last Undo emptied the plan.

## Since then
- Batches 1 and 2 (`0d5dcf6`) and the layout moves (`8a4b8f4`) are pushed.
- Route editing: planned routes reopen if the installed database draws the same line; Save copy (default) or Save original. Imported GPX routes are view-and-follow only. Saving over a followed route sends it again.
