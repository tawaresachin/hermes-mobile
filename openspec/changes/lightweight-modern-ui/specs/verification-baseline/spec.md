# Spec Delta

## Purpose

"Faster to scan and send" is claimed only against a pre-work baseline and an on-device check matrix, so a visual pass that compiles but regresses interaction is never reported as done.

## ADDED Requirements

### Requirement: Baseline captured before restyling
Before any screen is restyled, the team SHALL record baseline values for the decided bar (taps-to-send, time-to-first-token, streaming frame time, APK size) on a named device and build, and the recorded bar SHALL name which 2–3 user tasks must measurably improve.

#### Scenario: Baseline exists before first restyle
- **WHEN** the first screen migration begins
- **THEN** baseline numbers for the decided bar are recorded and citable, with device and build identified

#### Scenario: Bar is decidable before work starts
- **WHEN** a reviewer asks which tasks must get faster and by what check
- **THEN** the recorded bar answers with named tasks and a numeric or observable check per task

### Requirement: Device check matrix per state
Each restyled screen and state SHALL be checked on device (or screenshots) in light and dark schemes, at small width, large font, IME open, offline, and streaming — as applicable — before it is called done.

#### Scenario: Chat checked in the failing configurations
- **WHEN** Chat is marked done
- **THEN** evidence exists for light/dark, small width, large font, IME open, offline, and streaming, or an explicit recorded waiver per missing cell

#### Scenario: Compile alone is not done
- **WHEN** a build passes `assembleDebug` but no device/screenshot evidence exists for a state
- **THEN** that state is reported as not done

### Requirement: No new dependency without a deletion
A new UI dependency SHALL be added only alongside a deletion of at least as much code (or an unused dependency removed in the same change), and unused declared UI dependencies SHALL be removed.

#### Scenario: Unused window-size dependency removed
- **WHEN** `material3-window-size-class` is unused by any restyled screen
- **THEN** it is removed in the same change rather than kept "just in case"

#### Scenario: Addition justified by deletion
- **WHEN** a change adds a dependency
- **THEN** the same change deletes code or a dependency of comparable weight, recorded in the change notes

### Requirement: Polling and state foundation verified
Restyled screens SHALL be backed by one shared status flow (no duplicate per-screen polling loops) and by state split out of god files, verified by the device matrix rather than by code inspection alone.

#### Scenario: Single polling source observed
- **WHEN** Home, Chat, and Settings are open in sequence on device
- **THEN** connection state updates identically on all three from the shared flow, with no per-screen stale divergence
