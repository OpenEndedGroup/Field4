const test = require("node:test");
const assert = require("node:assert/strict");
const panesLib = require("./tab-panes.cjs");
const {
  createPanes, isSplit, groupOf, focusedTabId, paneName, allTabIds, addTab, showTab, focusPane,
  removeTab, moveTab, splitTab, unsplit, setRatio, ratioAt, layout, DIVIDER_WIDTH,
} = panesLib;

// groups like [["a", "b"], ["c"]], showing the first tab of each unless `shown` says otherwise.
const panesWith = (groups, { shown, focused = 0 } = {}) => ({
  ...createPanes(),
  groups: groups.map((ids) => ids.slice()),
  shown: shown ? shown.slice() : groups.map((ids) => ids[0] ?? null),
  focused,
});

test("new tabs join the focused group, and showing one focuses its pane", () => {
  const panes = createPanes();
  addTab(panes, "a");
  showTab(panes, "a");
  addTab(panes, "b");
  addTab(panes, "b");
  assert.deepEqual(panes.groups, [["a", "b"]]);
  assert.equal(focusedTabId(panes), "a");

  const split = panesWith([["a"], ["b"]], { focused: 1 });
  addTab(split, "c");
  assert.deepEqual(split.groups, [["a"], ["b", "c"]]);
  showTab(split, "a");
  assert.equal(split.focused, 0);
  assert.equal(showTab(split, "zzz"), false);
});

test("a tab shows in its own group's pane, whichever pane was focused", () => {
  const panes = panesWith([["a", "b"], ["c", "d"]], { focused: 0 });
  showTab(panes, "d");
  assert.deepEqual(panes.shown, ["a", "d"]);
  assert.equal(focusedTabId(panes), "d");
});

test("splitting moves a tab into a new group on that side; its old pane shows a neighbour", () => {
  const right = panesWith([["a", "b", "c"]], { shown: ["b"] });
  assert.equal(splitTab(right, "b", "right"), true);
  assert.deepEqual(right.groups, [["a", "c"], ["b"]]);
  assert.deepEqual(right.shown, ["c", "b"]);
  assert.equal(focusedTabId(right), "b");

  const left = panesWith([["a", "b", "c"]], { shown: ["a"] });
  splitTab(left, "c", "left");
  assert.deepEqual(left.groups, [["c"], ["a", "b"]]);
  assert.deepEqual(left.shown, ["c", "a"]);
  assert.equal(left.focused, 0);

  const last = panesWith([["a", "b"]], { shown: ["b"] });
  splitTab(last, "b", "right");
  assert.deepEqual(last.shown, ["a", "b"]);
});

test("the only tab cannot be split", () => {
  const panes = panesWith([["a"]]);
  assert.equal(splitTab(panes, "a", "right"), false);
  assert.deepEqual(panes.groups, [["a"]]);
});

test("splitting into a split moves the tab across, or just shows it if it is on that side", () => {
  const across = panesWith([["a", "b"], ["c"]]);
  splitTab(across, "b", "right");
  assert.deepEqual(across.groups, [["a"], ["c", "b"]]);
  assert.deepEqual(across.shown, ["a", "b"]);
  assert.equal(across.focused, 1);

  const same = panesWith([["a", "b"], ["c"]], { focused: 1 });
  splitTab(same, "b", "left");
  assert.deepEqual(same.groups, [["a", "b"], ["c"]]);
  assert.deepEqual(same.shown, ["b", "c"]);
  assert.equal(same.focused, 0);
});

test("moving the last tab out of a side ends the split", () => {
  const panes = panesWith([["a", "b"], ["c"]], { focused: 1 });
  moveTab(panes, "c", 0, 1);
  assert.deepEqual(panes.groups, [["a", "c", "b"]]);
  assert.deepEqual(panes.shown, ["c"]);
  assert.equal(isSplit(panes), false);
  assert.equal(focusedTabId(panes), "c");
});

test("reordering within a group neither shows nor focuses the tab", () => {
  const panes = panesWith([["a", "b", "c", "d"], ["e"]], { shown: ["b", "e"], focused: 1 });
  moveTab(panes, "a", 0, 3);
  assert.deepEqual(panes.groups[0], ["b", "c", "a", "d"]);
  moveTab(panes, "d", 0, 0);
  assert.deepEqual(panes.groups[0], ["d", "b", "c", "a"]);
  moveTab(panes, "c", 0, Infinity);
  assert.deepEqual(panes.groups[0], ["d", "b", "a", "c"]);
  moveTab(panes, "b", 0, 1);
  assert.deepEqual(panes.groups[0], ["d", "b", "a", "c"]);
  assert.deepEqual(panes.shown, ["b", "e"]);
  assert.equal(panes.focused, 1);
});

test("moving into the other group inserts at the index and shows the tab there", () => {
  const panes = panesWith([["a", "b"], ["c", "d"]], { shown: ["a", "c"] });
  moveTab(panes, "a", 1, 1);
  assert.deepEqual(panes.groups, [["b"], ["c", "a", "d"]]);
  assert.deepEqual(panes.shown, ["b", "a"]);
  assert.equal(panes.focused, 1);
  assert.equal(moveTab(panes, "zzz", 0, 0), false);
  assert.equal(moveTab(panes, "a", 2), false);
});

test("unsplit keeps every tab, left group first, showing the focused one", () => {
  const panes = panesWith([["a", "b"], ["c", "d"]], { shown: ["a", "d"], focused: 1 });
  unsplit(panes);
  assert.deepEqual(panes.groups, [["a", "b", "c", "d"]]);
  assert.deepEqual(panes.shown, ["d"]);
  assert.equal(panes.focused, 0);
});

test("closing a shown tab shows its neighbour in the same group; closing a side's last tab ends the split", () => {
  const panes = panesWith([["a", "b", "c"], ["d"]], { shown: ["b", "d"], focused: 0 });
  removeTab(panes, "b");
  assert.deepEqual(panes.shown, ["c", "d"]);
  removeTab(panes, "c");
  assert.deepEqual(panes.shown, ["a", "d"]);
  assert.equal(panes.focused, 0);
  removeTab(panes, "d");
  assert.deepEqual(panes.groups, [["a"]]);
  assert.equal(focusedTabId(panes), "a");
  assert.equal(removeTab(panes, "zzz"), false);
  removeTab(panes, "a");
  assert.deepEqual(panes.groups, [[]]);
  assert.equal(focusedTabId(panes), null);
});

test("closing a hidden tab leaves the shown ones alone", () => {
  const panes = panesWith([["a", "b"], ["c"]], { focused: 1 });
  removeTab(panes, "b");
  assert.deepEqual(panes.shown, ["a", "c"]);
  assert.equal(panes.focused, 1);
});

test("focusPane ignores a pane that does not exist; groupOf, paneName and allTabIds", () => {
  const panes = panesWith([["a", "b"]]);
  focusPane(panes, 1);
  assert.equal(panes.focused, 0);
  assert.equal(paneName(panes, "a"), null);
  const split = panesWith([["a", "b"], ["c"]]);
  assert.equal(groupOf(split, "c"), 1);
  assert.equal(paneName(split, "a"), "left");
  assert.equal(paneName(split, "c"), "right");
  assert.equal(paneName(split, "b"), null);
  assert.deepEqual(allTabIds(split), ["a", "b", "c"]);
});

test("one pane fills the area below the strip", () => {
  assert.deepEqual(layout(panesWith([["a"]]), { width: 1000, height: 700, top: 44 }), {
    panes: [{ tabId: "a", x: 0, y: 44, width: 1000, height: 656 }],
    divider: null,
  });
});

test("two panes share the width around the divider, and neither gets narrower than the minimum", () => {
  const panes = panesWith([["a"], ["b"]]);
  const even = layout(panes, { width: 1006, height: 700, top: 44 });
  assert.deepEqual(even.panes[0], { tabId: "a", x: 0, y: 44, width: 500, height: 656 });
  assert.deepEqual(even.divider, { x: 500, y: 44, width: DIVIDER_WIDTH, height: 656 });
  assert.deepEqual(even.panes[1], { tabId: "b", x: 506, y: 44, width: 500, height: 656 });

  setRatio(panes, 0.1);
  assert.equal(layout(panes, { width: 1006, height: 700 }).panes[0].width, panesLib.MIN_PANE_WIDTH);
  setRatio(panes, 0.9);
  assert.equal(layout(panes, { width: 1006, height: 700 }).panes[1].width, panesLib.MIN_PANE_WIDTH);

  const tiny = layout(panesWith([["a"], ["b"]]), { width: 106, height: 100 });
  assert.equal(tiny.panes[0].width + DIVIDER_WIDTH + tiny.panes[1].width, 106);
});

test("ratios clamp, and ratioAt inverts the divider position", () => {
  const panes = createPanes();
  setRatio(panes, 5);
  assert.equal(panes.ratio, 0.9);
  setRatio(panes, NaN);
  assert.equal(panes.ratio, 0.9);
  assert.equal(ratioAt(503, 1006), 0.5);
  assert.equal(ratioAt(10, 4), 0.5);
});
