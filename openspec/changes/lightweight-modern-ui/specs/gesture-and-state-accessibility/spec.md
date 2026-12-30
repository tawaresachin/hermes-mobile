# Spec Delta

## Purpose

Hidden gestures always have a visible equivalent, touch targets are reachable, small text meets contrast, motion respects reduced-motion settings, and action-needed states never rely on color alone.

## ADDED Requirements

### Requirement: Visible equivalent for every hidden gesture
Every gesture-only action (swipe-to-reply/edit, double-tap, long-press wake) SHALL have a visible on-screen equivalent discoverable without instruction, and no action SHALL be gesture-only.

#### Scenario: Reply without swiping
- **WHEN** the user wants to reply to a message and never swipes
- **THEN** a visible reply affordance on or near the message performs the same action

#### Scenario: Wake without long-press
- **WHEN** the user wants to start voice and never long-presses
- **THEN** a labelled voice control is visible on the screen

### Requirement: Agent-meaningful message constants
Message-level state indicators SHALL use agent-meaningful states (e.g. queued / sent / running / done / failed), and SHALL NOT use Telegram-style read-delivery ticks.

#### Scenario: Failed send is distinct
- **WHEN** a message send fails
- **THEN** the message shows a failed state with a retry action, distinct from queued and done

### Requirement: Minimum 48dp touch targets
Every tappable control SHALL present a touch target of at least 48dp in both dimensions, with no exceptions for overflow, stop, or composer icon buttons.

#### Scenario: Small icon buttons are reachable
- **WHEN** the user taps the message overflow, Stop, or composer icon buttons
- **THEN** each target measures at least 48dp and registers the tap reliably at large font settings

### Requirement: AA contrast for small text
Small text (labels, timestamps, meta) SHALL meet WCAG AA contrast (at least 4.5:1) against its actual background in both schemes, with no white-at-alpha text on light bubbles.

#### Scenario: Timestamps legible on light bubble
- **WHEN** a timestamp renders over the light user-bubble background
- **THEN** its contrast ratio is at least 4.5:1 in light mode

### Requirement: Reduced motion honored
Infinite or looping animations (waveform, thinking indicators, orb/pulse) SHALL stop or become static when the system reduced-motion setting is on.

#### Scenario: Reduced motion stills animation
- **WHEN** reduced motion is enabled and the voice or thinking indicator would animate
- **THEN** the indicator is shown statically with the same informational content

### Requirement: Non-color-only action states
States requiring action (approval needed, error, disconnected) SHALL be conveyed by text and shape/icon as well as color, never by color alone.

#### Scenario: Approval identifiable without color perception
- **WHEN** an approval is needed, viewed by a user who cannot distinguish the accent color
- **THEN** the approval is identifiable from its label and icon alone
