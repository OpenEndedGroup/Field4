#!/usr/bin/env node
/** Open the actual portable file offline and run its optional window.figureCheck() contract. */
import { createRequire } from 'node:module';
import { pathToFileURL } from 'node:url';
import { resolve } from 'node:path';
import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';

const [, , file, screenshot] = process.argv;
if (!file) throw Error('Usage: node tools/check_portable_figure.mjs figure.html [screenshot.png]');
const require = createRequire(import.meta.url);
const { chromium } = require(process.env.FIELD_PLAYWRIGHT_MODULE || 'playwright');
const browser = await chromium.launch({ executablePath: process.env.FIELD_CHROMIUM_EXECUTABLE || undefined });
try {
    const url = pathToFileURL(resolve(file)).href;
    const context = await browser.newContext({
        offline: true,
        serviceWorkers: 'block',
        viewport: { width: 1100, height: 760 },
    });
    const failures = [];
    await context.route('**/*', route => {
        const request = route.request();
        if (request.url() === url || /^(data|blob):/.test(request.url())) return route.continue();
        failures.push('External dependency: ' + request.url());
        return route.abort();
    });
    await context.routeWebSocket('**/*', socket => {
        failures.push('WebSocket: ' + socket.url());
        return socket.close();
    });
    const page = await context.newPage();
    page.on('pageerror', error => failures.push(error.message));
    await page.goto(url);
    const check = await page.evaluate(async () => {
        await document.fonts.ready;
        if (!document.body?.childElementCount) throw Error('Empty figure');
        if (typeof window.figureCheck !== 'function') return null;
        const result = await window.figureCheck();
        if (result === false) throw Error('figureCheck failed');
        return result ?? true;
    });
    if (screenshot) await page.screenshot({ path: screenshot, fullPage: true });
    if (failures.length) throw Error(failures.join('\n'));
    const bytes = await readFile(file);
    console.log(JSON.stringify({ file, bytes: bytes.length, sha256: createHash('sha256').update(bytes).digest('hex'), check }));
} finally {
    await browser.close();
}
