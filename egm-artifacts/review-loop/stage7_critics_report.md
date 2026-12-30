# Stage 7 — Critics (design / style / structural) on revised v7

Target: `design-proposals/v7-v6-aligned-screens.html` (after blocker fixes: self-contained §10 legends, FILL samples corrected, §11 appendix quarantined).

## Design critic — Verdict: Do not approve as normative implementation spec (approvable as visual direction)
- **Blocker:** Polysemy persists. Filled+amber = pinned and favourite; `check_circle` green = tool success/connected/session/active/selected; §8 exemplar `chat_bubble` is neither pinned nor favourite; `auto_awesome`/`terminal` overloaded; §10 label list omits mocked controls (`person`, `expand_more`, `chevron_right`, trailing `history`, `star`, mic-submit §8). Needs single-valued glyph×state×label table covering every mock element; fix §8 exemplars.
- **Blocker:** Normative coverage delegated outside file. Captions cite absent v3/v5/v6; only 4/12 Settings sections exemplified, other 8 "transcribed at implementation"; destinations undefined for `person`, chat-header `expand_more`, Sessions header `archive`, Kanban card `chevron_right`. Either enumerate all 12 + define every action destination, or downgrade to "sample rows only" non-normative.
- **Major:** Brand migration understated/unverified: indigo→paper/#0088CC is full rebrand, no token table (light/dark), no measured WCAG contrast (11px accent tab plausibly fails AA), no Color.kt migration/rollback/phasing. "Lightweight" not established by "no IA change" alone.
- **Major:** External assets contradict self-contained/no-new-dependencies: font woff2 + 3 brand PNGs uninventoried (size/hash/licence/subsetting); Android font/variation-axis behaviour unspecified; §10 deletion exit breaks them; body breaches §11 quarantine (font, Color.kt, silhouette adoption).
- **Major:** No failure/empty/loading states: gateway-unreachable (primary failure) unspecced; Voice only "Listening…", no thinking/speaking/muted/error/reduced-motion; Terminal chrome-only exemption unjustified. Needs per-surface state matrix.
- **Major:** Interaction unspecified: ~17–22px icon glyphs, no 48dp hit-area rule; "See all" 12px; Kanban collapsed columns no expand interaction; no truncation/dynamic-type rules; px→dp mapping unstated.
- **Major:** Launcher/notification claims unverified: ≥48px, 805B "unused", rasterization layers asserted without inventory/densities/safe-zone/API fallback (monochrome API 33+); 40px white-on-dark mock misrepresents system-tinted alpha mask. Verify or mark §9 non-normative.
- **Major:** §11 economics unmeasured (no baseline APK/device/method; font cost uncounted); no owner/version/QA glyph→screen checklist/metric; retain HTML as audit record, don't delete.
- **Nit:** Real username/home path/LAN IP in mocks — replace with synthetic placeholders.

## Structural critic — 2 Blocker, 4 Major, 3 Nit
- **Blocker:** Self-containment false: depends on `assets/fonts/material-symbols-rounded.woff2` + brand PNGs; font absent from repo, PNGs only under `app/src/main/res/drawable/`; without them glyphs degrade to ligature text.
- **Blocker:** §10 completeness claim false: label list omits `content_copy`, `visibility`, `person`; `expand_more`/`chevron_right` get prose, not labels.
- **Major:** §11 quarantine is prose-only; same-level H2/styling as §§1–10; implementation instructions leak into body (Color.kt line 48, rasterization 144, transcribe-at-implementation 152).
- **Major:** Repeated deference to absent v3/v5/v6 section numbers (headings/captions) contradicts self-contained intro; "v6 §1 revamped, verbatim" unauditable.
- **Major:** No-IA-change unverifiable for Settings: §3 shows 3 sample rows, caption asserts 12 sections, §10 defers inventory to app at implementation.
- **Major:** Governing FILL rule defined in §8 after §§1–7 depend on it (drift/restating); §8 "mic-submit (dark disc)" is orphan — in no mock, absent from §10.
- **Major:** Scope exceeds root problem (glyph polysemy) + lightweight constraint: palette mandate + §9 launcher/notification rasterization/asset adoption; §9 shoehorns two surfaces into one phone frame, breaking one-screen-per-section pattern.
- **Nit:** §3 combines Sessions+Settings under one H2. **Nit:** §10 run-on `<br>` paragraphs, no sub-headings/lists; "Unchanged" para headingless between §10/§11. **Nit:** compressed single-line sections, scattered inline styles, table lacks thead/scope, title/H1 terminology drift.
- Conforming: clean heading hierarchy; 3-tab IA consistent.

## Style critic — Major revision for calibration/conciseness, no blocker (7 Major, 4 Nit)
1. "Self-contained/normative/verbatim" conflicts with dependence on absent v3/v5/v6 — restate rules in-file or mark legacy refs non-normative history; drop "verbatim".
2. "Normative source" vs "throwaway prototype, delete after" give opposite authority/retention — pick one lifecycle statement.
3. Absolute causal claims ("caused misread state", "one glyph one meaning") unevidenced and weakened by §10 multi-meaning qualified-by-label — calibrate to intended risk reduction; use §10 rule.
4. §9 current-behaviour claims (unused asset, system rasterizes densities) uncited — cite app file/commit or recast as requirement; drop "dead".
5. §11 uncalibrated quantities (raster diet, caduceus, R8, −336/−149 KB) no baseline/variant/method/date — identify or remove figures.
6. Repeated defensive negatives ("not a tab", "no rewrite", "Unchanged on purpose") bloat — drop echoes, keep one prohibition/preservation statement at first relevant screen or §10.
7. Inconsistent conventions for glyph tokens vs visible labels vs concepts vs superseded names — standardise: code=token, quotes=visible label, plain=concept.
8. Nit: jargon/metaphor ("quarantined", "swarm", "hub", "chrome", "primary carrier", "AI verb", "raster diet", "WhatsApp-style") — use literal terms.
9. Nit: filler/intensifiers ("deliberate", "never", "entirely", "on purpose", "ships with") — drop; align title/H1 terminology.
10. Nit: locale inconsistency (Reorganised/favourite vs rasterizes) — pick one.
11. Nit: §1 "primary carrier" repeats §10 less precisely ("redundant cues") — drop or cross-reference.

## Root synthesis
All three critics converge: the revised v7 is a good visual-direction mock but overclaims normative completeness. Honest resolutions: (a) downgrade claim to "visual direction + sample rows, non-normative where it says sample", OR complete the inventories (12 Settings rows are knowable from the app code — the reviewers demand transcription now, not at implementation); (b) glyph×state×label table for every mocked element + fix §8 exemplars (chat_bubble→push_pin/star; remove or mock mic-submit); (c) either vendor/inventory font+PNGs or drop the self-contained claim and the delete-after exit condition; (d) recalibrate unevidenced/unmeasured claims (colour contrast, rasterization, −KB figures, "805B unused", "caused misread") to requirements or cite sources; (e) state matrix + hit-area/truncation rules — either specify minimal versions or explicitly scope them out as implementation-phase decisions. These are Stage 8 inputs; none requires IA change or new dependencies in the spec itself.
