# Stage 8 — Implementation Readiness (v7)

Verdict: Not implementation-ready as a normative spec. Usable as visual direction for sampled glyph swaps; implementer must still invent token mappings, Settings inventory, action destinations, asset delivery, state handling, touch/truncation rules. Closest to ready: FILL-0-at-rest/FILL-1-active rule (§8, once exemplars fixed) and sampled renames §§5–7.

## Blockers
1. **Polysemy persists** — no single-valued glyph×state×label table. `check_circle` green = tool success/connected/session/active/selected; filled+amber = pinned+favourite; `auto_awesome`/`terminal` multi-meaning; §8 `chat_bubble` exemplar is neither pinned nor favourite; mic-submit disc orphan (no mock, not in §10); unpinned resting state undecided.
2. **§10 labels incomplete** — omits/misstates `person`, trailing `history`, `star`, `visibility`, `content_copy`; `expand_more`/`chevron_right` prose not labels.
3. **Coverage delegated** — 12 Settings sections asserted, ~4 exemplified, rest "transcribed at implementation".
4. **Action destinations undefined** — `person`, chat `expand_more`, Sessions header `archive`, Voice model ▾, Kanban `default ▾`/`restart_alt`, Kanban card `chevron_right`.
5. **Brand/token migration unspecified** — no old→new Color.kt mapping, no dark/disabled/on-accent/error-container tokens, no phasing/rollback; §10 colour semantics conflict with blocker 1.
6. **Assets uninventoried** — font woff2 + 3 brand PNGs: no size/hash/licence/version/subsetting; Android delivery (ImageVector vs font, variable-axis) undecided; self-contained claim + delete-after exit incompatible.

## Majors
7. No failure/empty/loading matrix (gateway-unreachable, Voice states, empty lists, Terminal connect failure).
8. Interaction geometry unspecified (px→dp/sp, 48dp hit areas, truncation, dynamic type, Kanban column expand).
9. §9 launcher/notification claims unverifiable (≥48px, 805B unused, rasterization layers, monochrome API 33+, alpha-mask mock misrepresentation).
10. No §→file/component change list or acceptance/QA checklist; §11 −KB figures unmeasured.
11. Unmeasured contrast (11–12px muted/accent on paper plausibly fails WCAG AA).

## Nit
12. Real username/home path/LAN IP in Terminal mock — replace with synthetic placeholders.

## Synthesis with Stage 7
Stages 7+8 converge identically. Two honest paths: (A) downgrade v7 to "visual direction, sample rows only, non-normative where sampled" — legitimate for a throwaway prototype, ship glyph swaps as conventions; (B) complete it to normative: glyph×state×label table for every element, enumerate 12 Settings sections from app code, define every control destination, token table with measured contrast + dark mode, asset inventory + delivery decision, minimal state matrix + hit-area/truncation rules, §→file map + QA checklist, fix §8 exemplars, synthetic placeholders, recalibrate unmeasured claims (contrast, rasterization, −KB, "805B unused"). Path B needs no IA change and no new dependencies in the spec itself; it is more work in the spec, less invention in implementation.
