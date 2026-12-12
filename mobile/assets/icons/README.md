# assets/icons

The line icons used inside the app, drawn by `src/components/Icon.tsx`. Each one is a 72 by 72 PNG,
black on a transparent background, so the app can tint it with any theme color at run time
(docs/adr/0019).

They are drawn on a 24 by 24 grid with 2-point round strokes, then exported at three times that
size so they stay sharp on every screen.

To add one:

1. Draw it on the same 24 by 24 grid, with 2-point round strokes and round joins.
2. Export it as a 72 by 72 black PNG with a transparent background, named in kebab case, for
   example `user-plus.png`.
3. Add it to the `SOURCES` list in `src/components/Icon.tsx`.

Icons: arrow-up, barbell, bell, calendar, check, chevron-down, chevron-left, chevron-right, clipboard,
close, comment, edit, feed, heart, heart-filled, locate, map, minus, moon, more, phone, pin, plus,
search, settings, sliders, sun, trophy, user, user-plus.
