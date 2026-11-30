# Field fonts

`iosevka-field.toml` is the existing Iosevka Field code-font build plan.

Text frames use **Field Etoile**, derived from the official Iosevka Etoile 34.7.0 webfonts. Etoile's
quasi-proportional slab-serif text faces are retained. The only glyph-default change promotes
`zero.cv10-5` (upstream `cv10=5`, `tall-reverse-slashed`) to U+0030, matching the zero setting in
`iosevka-field.toml`. Glyph outlines are unmodified; the six derivative faces get their own
family/PostScript names. The upstream copyright and SIL OFL travel with the webfonts in
`src/jsMain/resources/woff2/field-etoile-LICENSE.txt` and in their embedded font metadata.

Rebuild light, light italic, regular, italic, bold and bold italic:

```sh
curl -fL -o /tmp/PkgWebFont-IosevkaEtoile-34.7.0.zip \
  https://github.com/be5invis/Iosevka/releases/download/v34.7.0/PkgWebFont-IosevkaEtoile-34.7.0.zip
uv run tools/fonts/build_field_etoile.py --archive /tmp/PkgWebFont-IosevkaEtoile-34.7.0.zip
```

The script pins FontTools and checks the archive SHA256 before deriving WOFF2 files. It reopens each
output to verify the default zero, unchanged outline, distinct advance widths for `i` and `W`, and
family identity. It preserves the full upstream character coverage and OpenType layout tables.

Sources: [Iosevka release](https://github.com/be5invis/Iosevka/releases/tag/v34.7.0),
[upstream variant table](https://github.com/be5invis/Iosevka/blob/v34.7.0/doc/character-variants.md),
[upstream license](https://github.com/be5invis/Iosevka/blob/v34.7.0/LICENSE.md).

## Field Spark

**Field Spark** is a small generated font of sparkline glyphs: 33 bar heights at `U+E900–E920`, a
blank of the same width at `U+E921`, and a 16×16 table of line segments at `U+EA00–EAFF` (from
level `a` to level `b` at `U+EA00 + 16a + b`), each half a semi-condensed Iosevka cell wide. It is
pure geometry made by the script, not derived from Iosevka, and Iosevka Field leaves those
codepoints empty. `iosevka.css` registers it inside the `'Iosevka Web'` family with a
`unicode-range`, once per Iosevka face with the same weight, stretch and style, because a browser
only composes faces by `unicode-range` among rules whose descriptors match. Any text Field sets in
Iosevka therefore draws these codepoints from it. `afield.ui.visualization.sparkline` maps values
onto them.

Rebuild the font and regenerate the registration block in `iosevka.css` (both reproducible):

```sh
uv run tools/fonts/build_field_spark.py
```
