# Spec Delta

## Purpose

Every destination is reachable through one labelled entry point from a single declarative table, so navigation is predictable, drawable-free of tap hacks, and identical no matter where the user starts.

## ADDED Requirements

### Requirement: One labelled entry point per destination
Every destination (Home, Chat, Voice, Sessions, Kanban, Terminal, Settings) SHALL have exactly one labelled entry point in the navigation UI, driven by a single declarative destination table, and SHALL NOT be reachable only through a hidden icon, long-press, or unlabeled surface.

#### Scenario: Voice reached from its label
- **WHEN** the user opens the destination list
- **THEN** Voice, Sessions, Kanban, and Terminal each appear with a text label, not only in bottom navigation or a drawer icon set

#### Scenario: Same destination, same route everywhere
- **WHEN** the user navigates to Sessions from Chat and from Settings
- **THEN** both paths arrive at the same Sessions screen via the same destination definition

### Requirement: No tap-gate or one-shot navigation hacks
Navigation SHALL NOT depend on timed tap gates or global one-shot navigation objects; a tap on a destination SHALL navigate deterministically on first tap.

#### Scenario: First tap navigates
- **WHEN** the user taps a destination entry once
- **THEN** navigation completes immediately, with no swallowed first tap and no 250ms gate retry

### Requirement: Sessions scannable, one delete model
Sessions SHALL have one entry point, one row implementation, and one delete risk model everywhere, and each row's preview SHALL show scannable content (latest message snippet), not a message count.

#### Scenario: Delete asks the same way everywhere
- **WHEN** the user deletes a session from any surface that offers deletion
- **THEN** the same confirmation (or undo) model applies, with no surface deleting immediately while another confirms

#### Scenario: Row preview is content
- **WHEN** the user scans the session list
- **THEN** each row shows a snippet of the session's latest content identifying the conversation

### Requirement: Settings navigable by section
Settings SHALL be organized into navigable sections reachable without one continuous scroll, and SHALL NOT duplicate Connection/Account status or primary actions in two places.

#### Scenario: Section reached directly
- **WHEN** the user wants a specific settings area (e.g. model/provider or connection)
- **THEN** that area is reachable from a section list in at most two taps, with no 1,246-line single scroll

#### Scenario: Status shown once
- **WHEN** the user opens Settings sections that mention connection or account state
- **THEN** that status appears in exactly one section with one wording

### Requirement: Explicit start destination
The app SHALL have exactly one start destination, decided explicitly and recorded in the change, and launching the app SHALL land there deterministically.

#### Scenario: Cold launch lands on the start destination
- **WHEN** the user cold-launches the app
- **THEN** the start destination is the first screen, every time, with no Home-then-redirect flash
