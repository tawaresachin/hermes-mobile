# Spec Delta

## Purpose

Every chat state (thinking, streaming, tool running, queued, approval, disconnected, error) has exactly one home, one plain-language wording, and one visual treatment, so the user never has to reconcile competing status channels.

## ADDED Requirements

### Requirement: One home per state
Each state in the inventory (thinking / streaming / tool running / queued / approval needed / model / disconnected / context low / error) SHALL be displayed in exactly one place with exactly one wording, and no state SHALL be duplicated between the header subtitle, a status bar, a dot row, and an above-composer meter.

#### Scenario: Connection shown once, only when unhealthy
- **WHEN** the connection is healthy and stable past the debounce window
- **THEN** no persistent "Connected" indicator occupies chat surface

#### Scenario: Disconnection still surfaces after debounce
- **WHEN** the connection drops and stays down past the debounce window
- **THEN** the single connection slot shows the disconnected wording with the recovery action

### Requirement: Model identity stays stable
The active model name SHALL remain visible in the chat header at all times, including while streaming, and SHALL NOT be displaced by provider or streaming text.

#### Scenario: Model visible during streaming
- **WHEN** a response is streaming and the provider or activity text would normally take the header subtitle
- **THEN** the model name remains displayed in the header

#### Scenario: Model switch is announced in place
- **WHEN** the user switches model mid-session
- **THEN** the header's model name updates to the new model without other header text moving

### Requirement: Token use in exactly one place
Context/token usage SHALL be displayed in exactly one location with one wording, and SHALL NOT appear both in the header and above the composer.

#### Scenario: Usage read from its single home
- **WHEN** the user looks up token use during a long session
- **THEN** exactly one usage figure with one wording is found

### Requirement: Action-needed errors persist
An error that requires user action SHALL persist with its fixing action visible until resolved, and SHALL NOT auto-dismiss; transient notices MAY dismiss.

#### Scenario: Approval error does not vanish
- **WHEN** an approval or send error needs the user's action and no action is taken
- **THEN** the error and its fixing action remain visible indefinitely

#### Scenario: Transient notice dismisses
- **WHEN** a transient informational notice has been shown
- **THEN** it may auto-dismiss without losing any user-actionable content

### Requirement: Prioritised status slot
When multiple states are active, the visible status SHALL be the single highest-priority one (action-needed > error > approval > streaming/activity > connection), with lower states folded into it rather than stacked as separate bars.

#### Scenario: Approval outranks streaming
- **WHEN** a response is streaming and an approval becomes necessary
- **THEN** the approval is the visible status and the transcript is not shrunk by an additional stacked bar

#### Scenario: Stacked bars do not accumulate
- **WHEN** search, selection, reply, edit, meter, approval, and notices could all apply
- **THEN** at most one status bar is rendered at a time and the transcript keeps its height
