Vendored from npm, unmodified: `@xterm/xterm` 6.1.0-beta.340 (`lib/xterm.mjs`, `css/xterm.css`),
`@xterm/addon-image` 0.10.0-beta.335, `@xterm/addon-fit` 0.11.0 and `@xterm/addon-web-links` 0.12.0
(`lib/*.mjs`). MIT; see `LICENSE.txt`. Used by `terminal.html` (the `/pty` terminal).

The two betas are for kitty graphics: xterm 6.0.0 has no APC parser hook and addon-image 0.9.0 has
no kitty handler. Move both to stable releases together once xterm 6.1 and addon-image 0.10 ship.
To update, `npm pack` the packages and copy the same files.
