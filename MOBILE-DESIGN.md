# Siz Mobile Design Decisions

Single source of truth so every screen is designed from the same system, not reinvented.
Principles adapted (not copied) from the mobile UI skills compared in
https://www.youtube.com/watch?v=FCfBaLhU1vs — Draftbit Mobile Taste (MIT),
ehmo Platform Design Skills (MIT), Expo Skills (MIT), plus general
Material 3 / WCAG rules. Skills without a license were used for principles only.

## Identity
- Red / black / white glass. 60% neutral surface, 30% panel/glass, 10% red accent
  reserved for the primary action (Confirm, send, active state).
- One palette object: `SizTheme` (System / Light / Dark). No hard-coded accent colours
  in screens; mint/amber accents are banned.

## Layout
- 8-point spacing grid: tokens `SPACE_XS/S/M/L/XL_DP` = 4/8/16/24/32 in `SizTheme`.
- Respect safe areas: overlay sheet never covers status/navigation bars; content
  padding is a grid multiple.
- Hierarchy first: command bubble (what you said) → status label → body → actions.
  One primary action per sheet.

## Touch & type (WCAG / Material)
- Minimum touch target 48×48dp for every tappable element (`MIN_TOUCH_TARGET_DP`),
  including icon buttons, dismiss, mic, confirm/cancel.
- Body text ≥14sp, captions/labels ≥12sp, line spacing ≥4dp on body.
- Text scales with system font size (sp everywhere, never dp for text).
- Contrast: primary/secondary text ≥4.5:1 on panel in both themes; white on red
  accent for filled buttons.
- Every icon-only control has a `contentDescription`; state changes (pause/resume)
  update it.

## Motion
- Spring easing (`SizTheme.springFraction`), sheet rise + stagger 45ms, press-scale
  on icon buttons. Reduced motion: system animators off = instant appearance.
- Haptics on wake/confirm only, never on every tap.

## Audit checklist (run before shipping UI)
1. All touch targets ≥48dp. 2. No text <12sp. 3. Contrast both themes.
4. Spacing on 8pt grid. 5. contentDescription on icon controls.
6. Light + Dark + System checked. 7. Reduced-motion checked.
