# Token map — old → new

One scheme, role-named (`ui/theme/Color.kt`): primary (indigo) = brand/user/accent,
secondary (green) = success/done, tertiary (amber) = running/warning, error = failed.

| Old token | New role |
|---|---|
| `MaterialTheme.colorScheme.primary` / `primary` (chat bubbles) | `primary` |
| `MaterialTheme.colorScheme.primary`, `onPrimary` (voice/neon) | `primary`, `tertiary` |
| `TableBgDark/Light` | `surface` |
| `TableHeaderBgDark/Light` | `surfaceVariant` |
| `TableTextHeaderDark/Light` | `onSurface` |
| `TableTextBodyDark/Light` | `onSurfaceVariant` |
| `TableDividerDark/Light` | `outlineVariant` |
| `StatusError` | `error` |
| `HermesMotion.durShort/durMedium/durLong` | literals 150 / 250 / 400 ms at call sites |

## Colors (contrast-checked 4.5:1+ for the text they carry)

| Role | Light | Dark | Carries |
|---|---|---|---|
| primary | `#4338CA` | `#818CF8` | brand text, links, user bubble |
| onPrimary | `#FFFFFF` | `#1E1B4B` | text on primary |
| secondary | `#2E7D32` | `#81C784` | success/done text, icons |
| tertiary | `#8A5A00` | `#F2B544` | running/warning text, icons |
| error | `#B3261E` | `#F2B8B5` | error text |
| onSurface | `#191817` | `#F5F1EA` | body text |
| onSurfaceVariant | `#6B665F` | `#A49E94` | secondary text (large/meta) |

Pink (`#EC4899`-family) and neon violet/magenta are gone from UI roles.
`HermesGreen`/`HermesViolet` remain only for the logo gradient artwork.

## Type scale (`ui/theme/Type.kt`)

Five roles, nothing below 11sp: labelSmall 11/14, bodySmall 13/18, bodyMedium 15/20,
bodyLarge 16/24, titleMedium 16/22 semibold, titleLarge 18/22 semibold,
headlineSmall 20/26 semibold, headlineMedium 24/30 bold.

## Shapes & spacing

Shapes: small 12dp (chips/inputs), medium 16dp (bubbles/cards), large 28dp (sheets).
Spacing: `HermesSpacing` object — xs 4, sm 8, md 12, lg 16, xl 24, xxl 32.
