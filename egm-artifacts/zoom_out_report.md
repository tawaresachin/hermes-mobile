# Stage 5: Initial Zoom Out Review — v7 (`design-proposals/v7-v6-aligned-screens.html`)

Reviewers: `egm-zoom-out` (zoom-out-standard), `egm-inventive-catalyst` (Mode: REVIEW).
Scope: whole file (FeatureRange), no GoldfishContext, no DetailedRange (feature-spec only).
Preflight: 1 text target readable; predecessors v3/v5/v6 and `assets/fonts/`, `assets/brand/` referenced by the target are absent from the repo — recorded as Finding Z2 below, not filled by substitution.

## Zoom-out verdict

Conditionally sound at altitude — direction is simplification, but provenance and scope bundling need tightening before this is treated as settled direction. The file correctly refuses invented IA and data: no 5-tab bar, no Needs-input/Running cards with no data source, no Settings hub restructure, no terminal-as-sheet; 3 tabs, 12 Settings sections, Home-pill routes, voice orb and terminal WebView untouched. One-glyph-one-meaning plus FILL-at-rest/active-only is a genuine semantic simplification.

## Findings (egm-zoom-out)

### Z1 [Major] Symptom framed as goal — lines 44–54, captions passim
Stated problem is "the earlier preview diverged" (alignment to v6 as objective). Root problem recoverable from §3–§4 is glyph polysemy causing misread state (star = active+favourite, eye = capability+secret, `menu`/`dashboard`/`history` ambiguous). State that up front; with it, disambiguation decisions stand on user-task grounds independent of v6 numbers.

### Z2 [Major] Circular provenance / context insufficiency — lines 44–45, 147; line 4; lines 141–143
Authority is "v6 glyphs + v5 rules + v3 IA" with the per-screen table deferred to `v5-all-icons.html`, yet none of v3/v5/v6 nor `assets/fonts/...` / `assets/brand/...` exist in this repo. A fresh reader cannot verify any alignment claim. Fix: check in or pin the predecessors, or inline the glyph map; retire superseded HTMLs.

### Z3 [Major] Scope conflation — line 45 vs line 147
Line 45: "Nothing in `app/` changed; spec only." Line 147 bundles vendoring glyphs into `HermesIcons.kt` to drop `material-icons-extended`, and a quantified raster diet (−336 KB, −149 KB). Three separable decisions: (a) mock fidelity, (b) icon supply mechanism, (c) asset size. (b) is riskiest: no `HermesIcons.kt` exists; vendoring freezes a forked snapshot with manual re-sync tax, while the current dependency plus R8 (`app/build.gradle.kts:68–71`, already stripping unused icons) may already solve size. No measured bottleneck cited. Split (b)/(c) out with evidence; approve (a) now.

### Z4 [Major] "Same tokens" contradicts the code — line 48
Spec specifies accent `#0088CC` citing `Color.kt:11`; current `Color.kt` defines primary indigo `#4338CA` (lines 13/17), `#0088CC` nowhere. Either stale citation or an undeclared theme change to Telegram blue inside an "alignment" table. Decide explicitly: adopt existing indigo role, or record accent change as its own brand decision.

### Z5 [Nit] Throwaway-prototype risk — lines 3–42, 57–144
~40 lines bespoke CSS + nine hand-built frames re-implement UI in HTML (the drift mechanism), and prove webfont ligature rendering, not the Compose `ImageVector` path. Needs an exit condition: consumed by implementation, then deleted/superseded in-repo.

## Findings (egm-inventive-catalyst, REVIEW mode)

### I1 [Major] Conformance substitutes for a root problem — lines 44–54
Alignment with v6/v5/v3 treated as correctness; no evidence those decisions improve task success, learnability, or error reduction. Inversion: start from primary user jobs/frequency, then derive whether inherited 3-tab/Home-pill/12-section structure still fits; reopen five-tab as an evidence question, not a prohibited migration.

### I2 [Major] Handwritten parallel spec reproduces divergence — lines 3–43, 45, 147
Hand-carried colours/glyphs/layout while `app/` unchanged cannot demonstrate convergence. Extraction: one token/glyph-semantics source consumed by app and preview, or rendered app screens as the spec.

### I3 [Major] Frozen navigation vs discoverability — line 49; lines 68–75; §5–7
"Adding tabs = migration, reject" forecloses prominence following observed value. Voice/Sessions/Terminal/Kanban routed through identical Home pills regardless of frequency/criticality.

### I4 [Major] "One glyph, one meaning" overloads symbols — lines 77–100, 128–136
Sparkle = tool-ran + model-choice + voice-model; terminal glyph = destination + action; check = success + connectivity + selected. Compensating text pills ("Vision", "Active") show glyphs alone cannot carry the distinctions. Segmentation: explicit labels primary, glyphs redundant cues.

### I5 [Major] Two icon-delivery mechanisms unexamined as one — line 4 vs line 147
Preview proves real Material Symbols font; app step adopts vendored glyphs, without why the proven mechanism cannot serve the app. Treat icon delivery as one system decision (e.g. pre-subset font around required glyphs, shared by preview and product).

False-compromise note: compromises were detected (I1–I5); the zoom-out reviewer found none blocking beyond Z1–Z5.
