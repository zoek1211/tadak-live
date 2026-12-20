# Design: 타닥 라이브

The locked system. Every Hallmark run reads this first and pages share it. Change it on purpose; the file is the rule.

## System
- Genre: playful
- Vibe: cozy and cute, like talking with friends by a bonfire
- Shape of the first page: a night campsite (home); the rest are app screens
- Theme: custom, night camp (chosen by the owner on 2026-12-20 from mockups in `.hallmark/directions/`): a starry sky over a pine treeline, a campfire of logs, warm ember ground; no string lights, chairs or marshmallows (tried and rejected)
- Axes: dark/storybook-serif/warm · posture: night sky, ember ground, one amber signal
- Voice: friendly 해요체 ("아직 타는 불이 없어요. 먼저 불을 피워 볼까요?"). Legal text (terms, privacy, consent) keeps its wording.

## Tokens
`src/main/resources/static/css/tokens.css` is the source of truth. The roles:
```css
:root {
  --color-paper: oklch(15% 0.018 55);  --color-paper-2: oklch(21% 0.022 52);  --color-paper-3: oklch(25% 0.024 52);  --color-night-top: oklch(13% 0.02 280);
  --color-ink: oklch(95% 0.015 70.9);  --color-ink-2: oklch(85% 0.024 65.4);  --color-muted: oklch(74.3% 0.027 67.4);  --color-rule: oklch(31.8% 0.019 57);
  --color-accent: oklch(80% 0.15 65);  --color-accent-ink: oklch(18.1% 0.023 53.7);  --color-focus: oklch(76% 0.19 46);
  --color-ember: oklch(85.8% 0.126 76.7);  --color-ember-tint: oklch(29.8% 0.042 73.8);
  --font-display: "Gowun Batang", …;  --display-weight: 700;  --font-body: "Pretendard Variable", …;  --font-mono: ui-monospace, …;
  /* campsite: --color-star, --color-pine-back/-front, --color-glow, --color-log/-log-2/-log-line/-ring; mascot: --color-flame-edge, --color-flame-core, --color-cheek, --color-flame-badge/-badge-edge (body on the live badge) */
  --radius-frame: 28px;  --radius-card: 20px;  --radius-inner: 12px;  --radius-pill: 999px;  --shadow-card: 0 12px 28px -12px var(--color-shadow);
}
```
The spacing scale, the type scale, the easings and the durations are the scaffold's and live in `tokens.css`. `base.css` holds the Floor rules (overflow clip, focus ring, `word-break: keep-all` for Korean).

## Type
- Gowun Batang 700 for headings, the wordmark, card and broadcast titles, the footer sign-off and the download step numbers: a storybook serif, like stories told by the fire. Only weight 700 is loaded; always use `var(--display-weight)` with it. Chosen by the owner on 2026-12-20 over Bagel Fat One, Hahmlet, Gaegu, Dongle and Jua.
- Pretendard (variable) for body, buttons, badges, chips, tabs and `<strong>` (700). Small controls are never in the serif: its hairlines thin out inside pills.
- `font-synthesis: none` stops fake bold on the display face. Fonts: Gowun Batang from Google Fonts, Pretendard's dynamic-subset build from jsDelivr (see `fragments/layout :: head`).
- App-screen `h1` 2.25rem, `h2` 1.5rem; a page's first-screen head uses `--text-display-s`.

## Controls
- Primary: amber fill (`--color-accent`), `--color-accent-ink` text, pill, 44px (52px large), bold Pretendard
- Secondary: transparent with a `--color-rule-strong` outline, same radius and height; ghost for nav links
- Inputs: charcoal (`--color-paper-2`), 1px `--color-rule-strong`, `--radius-inner`, 48px; focus is an inset outline, never a border change

## Surfaces
- Night page, charcoal cards (`--color-paper-2`). The header is a bare bar (no pill or box) on the sky.
- Home is the campsite: `fragments/camp :: stars | treeline | logs`. The tree drawing is 2880 wide (viewBox -720..2160) so windows up to 2880px never scale it up and crop the tops; its lower 40% fades into the ground; a few `camp-trees__near` pines flank the fire on phones only. The first live hangs as a big screen in front of the trees, the mascot burns on the logs below it, the button is 옆에 앉기. With no live, the mascot sleeps on the logs. Ended lives are not listed on home (#136); they live under 내 정보 → 내 라이브 기록 (`.history-list`). Replays sit in a plain sideways rail (a log bench under it was tried and read as a progress bar).
- The mascot is 타닥이 (GLOSSARY; every copy is listed in `docs/tadagi.md`). It keeps the original silhouette (the hooked flame tip). Everywhere it appears (header logo, footer mark, the 16px live badge, scenes) it is one drawing, `mascotFace('<class>', mood)`: a two-tone body with the inner flame, the shine and a face; moods are base, happy, wow, sleepy, sorry. On the amber live badge (16px, the smallest use) only the body turns dark red (`--color-flame-badge`, edge `--color-flame-badge-edge`) so it doesn't melt into the pill, and the sub-pixel details (eye sparkles, shine, cheeks) hide while the smile thickens: checked at real 1x/2x size, not zoomed, only the eyes and smile stay crisp there. One face everywhere matters more than the extra detail. The only simpler copy is the 16px favicon. Coloured by `.brand-mascot__*`.
- Meta lines never join with "·"; put them on separate lines or space them apart.

## Motion
- Character: calm and alive like a fire: the campfire mascot sways, a few stars twinkle, three short sparks rise (never up into the broadcast screen). Hover is one signal. Under reduced motion all of it stops and the sparks hide.

## Exports
`tokens.css` in this project. Legacy names (`--bg`, `--surface`, …) are aliases in `app.css` for screens not yet moved; delete them once every screen uses `--color-*`.
