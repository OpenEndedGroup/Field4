// node --test tools/test_palette_fuzzy.cjs
// The palette matcher (src/commonMain/resources/paletteFuzzy.js) used by Open Anything and the
// Command Palette.
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { paletteFuzzyScore: score, paletteFuzzyMatch: match } = require('../src/commonMain/resources/paletteFuzzy.js');

const matches = (q, h) => Number.isFinite(score(q, h));

test('subsequences across word starts and humps match', () => {
    assert.ok(matches('rndr', 'renderer'));
    assert.ok(matches('fsel', 'Frame Selected'));
    assert.ok(matches('rcz', 'Reset Canvas Zoom'));
    assert.ok(matches('agc', 'agent_graphics_context'));
    assert.ok(matches('rtt', 'RenderToTexture'));
});

test('every query word must match, in any order', () => {
    assert.ok(matches('ren box', 'my renderer Box'));
    assert.ok(matches('box ren', 'my renderer Box'));
    assert.ok(!matches('ren qqq', 'my renderer Box'));
});

test('one dropped character is tolerated for longer words', () => {
    assert.ok(matches('rednerer', 'renderer'));
    assert.ok(matches('rendrer', 'renderer'));
    assert.ok(matches('selectde', 'Frame Selected'));
    assert.ok(!matches('xyz', 'Reset Canvas Zoom'));
});

test('missing letters do not match', () => {
    assert.ok(!matches('glctx', 'agent_graphics_context'));
    assert.ok(!matches('fs', 'Reset Canvas Zoom'));
});

test('better alignments rank higher', () => {
    assert.ok(score('frame', 'Frame Selected') > score('frame', 'Toggle drawing frame overlay'));
    assert.ok(score('fs', 'Frame Selected') > score('fs', 'diffuse shading'));
    assert.ok(score('renderer', 'renderer') > score('rndr', 'renderer'));
    assert.ok(score('cam', [['Camera', 1], ['', 0.6]]) > score('cam', [['Lights', 1], ['camera rig', 0.6]]));
});

test('positions pick the best alignment for highlighting', () => {
    assert.deepEqual(match('fs', 'Frame Selected').positions, [0, 6]);
    assert.deepEqual(match('sel', 'Frame Selected').positions, [6, 7, 8]);
});

test('long text falls back to contiguous matching', () => {
    const code = 'val x = 1\n'.repeat(60) + 'renderer.draw()';
    assert.ok(matches('renderer', code));
    assert.ok(!matches('rndr', code));
});

// Recency: palettePromoteRecent pulls recently picked rows into a leading "Recent" group.
const { palettePromoteRecent: promote } = require('../src/commonMain/resources/paletteFuzzy.js');
const DAY = 24 * 3600e3;
const NOW = 1_800_000_000_000;
const entry = (id, fuzzy, extra = {}) => ({ item: { id, ...extra }, fuzzy });
const usageOf = (table) => (item) => table[item.id];

test('with no query, recent picks lead, newest first', () => {
    const entries = [entry('a', 0), entry('b', 0), entry('c', 0), entry('d', 0)];
    const { recent, rest } = promote(entries, {
        now: NOW, usage: usageOf({ c: { last: NOW - 60e3, count: 1 }, a: { last: NOW - 3 * DAY, count: 1 } }),
    });
    assert.deepEqual(recent.map((e) => e.item.id), ['c', 'a']);
    assert.deepEqual(rest.map((e) => e.item.id), ['b', 'd']);
});

test('a recent pick must match about as well as the best match', () => {
    const entries = [entry('best', 120), entry('close', 100), entry('scrape', 40)];
    const { recent } = promote(entries, {
        query: 'ren', now: NOW,
        usage: usageOf({ close: { last: NOW - 60e3, count: 3 }, scrape: { last: NOW - 60e3, count: 9 } }),
    });
    assert.deepEqual(recent.map((e) => e.item.id), ['close']);
});

test('an exact match keeps old non-exact picks out of Recent', () => {
    const entries = [entry('exact', 130, { exactMatch: true }), entry('near', 125)];
    const { recent } = promote(entries, { query: 'x', now: NOW, usage: usageOf({ near: { last: NOW - 1e3, count: 5 } }) });
    assert.deepEqual(recent, []);
});

test('picks older than the window and the limit are left in place', () => {
    const entries = Array.from({ length: 8 }, (_, i) => entry(`r${i}`, 0));
    const table = Object.fromEntries(entries.map((e, i) => [e.item.id, { last: NOW - i * 60e3, count: 1 }]));
    table.r7 = { last: NOW - 40 * DAY, count: 50 };
    const { recent, rest } = promote(entries, { now: NOW, usage: usageOf(table) });
    assert.deepEqual(recent.map((e) => e.item.id), ['r0', 'r1', 'r2', 'r3', 'r4']);
    assert.deepEqual(rest.map((e) => e.item.id), ['r5', 'r6', 'r7']);
});
