// Which tabs a Field window has, how they are grouped, and which are showing.
//
// A window has one group of tabs, or two side by side (split view). Each group is shown in its own
// pane, with its tabs in the strip above it; `groups` holds each group's tab ids in strip order, left
// group first, and `shown` the tab each pane shows. `focused` indexes the pane the strip's find bar,
// back/forward and the window title follow — the one last clicked or typed in. `ratio` is the left
// pane's share of the width.
//
// main.js owns the views and the tab objects; this file owns only the bookkeeping and arithmetic, so
// it can be tested without Electron (tab-panes.test.cjs).

const DIVIDER_WIDTH = 6;
const MIN_PANE_WIDTH = 160;

function createPanes() {
  return { groups: [[]], shown: [null], focused: 0, ratio: 0.5 };
}

const isSplit = (panes) => panes.groups.length === 2;
const groupOf = (panes, tabId) => panes.groups.findIndex((group) => group.includes(tabId));
const focusedTabId = (panes) => panes.shown[panes.focused] ?? null;
const isShown = (panes, tabId) => tabId != null && panes.shown.includes(tabId);
const paneOf = (panes, tabId) => (tabId == null ? -1 : panes.shown.indexOf(tabId));
const paneName = (panes, tabId) => {
  if (!isSplit(panes)) return null;
  const index = paneOf(panes, tabId);
  return index === 0 ? "left" : index === 1 ? "right" : null;
};
const allTabIds = (panes) => panes.groups.flat();

// A new tab joins the focused group, at its end.
function addTab(panes, tabId) {
  if (groupOf(panes, tabId) >= 0) return;
  panes.groups[panes.focused].push(tabId);
}

// Show a tab in its own group's pane, and focus that pane.
function showTab(panes, tabId) {
  const group = groupOf(panes, tabId);
  if (group < 0) return false;
  panes.shown[group] = tabId;
  panes.focused = group;
  return true;
}

function focusPane(panes, index) {
  if (index >= 0 && index < panes.groups.length) panes.focused = index;
}

// Take a tab out of its group. A tab that was showing hands its pane to the tab after it, else the
// one before. Returns the group it was in.
function detach(panes, tabId) {
  const group = groupOf(panes, tabId);
  if (group < 0) return -1;
  const ids = panes.groups[group];
  const index = ids.indexOf(tabId);
  ids.splice(index, 1);
  if (panes.shown[group] === tabId) panes.shown[group] = ids[index] ?? ids[index - 1] ?? null;
  return group;
}

// A split whose group emptied becomes one pane again.
function collapseEmptyGroup(panes) {
  if (!isSplit(panes)) return;
  const empty = panes.groups.findIndex((ids) => ids.length === 0);
  if (empty < 0) return;
  const keep = 1 - empty;
  panes.groups = [panes.groups[keep]];
  panes.shown = [panes.shown[keep]];
  panes.focused = 0;
}

// A tab went away. Its pane shows a neighbour from the same group; the last tab of one side of a
// split ends the split. Unsplit, the last tab leaves nothing shown.
function removeTab(panes, tabId) {
  if (detach(panes, tabId) < 0) return false;
  collapseEmptyGroup(panes);
  return true;
}

// Move a tab to sit before the tab now at `index` in group `target` (past the end for the end of the
// group). Into another group, it shows there and that pane takes the focus; within its own group it is
// only reordered. `target` -1 or the group count starts a new group on that side, splitting the
// window; a tab alone in its group cannot leave it for a new one. Returns false for a move that
// cannot happen.
function moveTab(panes, tabId, target, index = Infinity) {
  const from = groupOf(panes, tabId);
  if (from < 0) return false;
  if (target < 0 || target >= panes.groups.length) {
    if (isSplit(panes) || panes.groups[from].length < 2) return false;
    detach(panes, tabId);
    if (target < 0) {
      panes.groups.unshift([tabId]);
      panes.shown.unshift(tabId);
      panes.focused = 0;
    } else {
      panes.groups.push([tabId]);
      panes.shown.push(tabId);
      panes.focused = 1;
    }
    return true;
  }
  const dest = panes.groups[target];
  let at = Math.max(0, Math.min(dest.length, Number.isFinite(index) ? Math.floor(index) : dest.length));
  if (from === target) {
    const current = dest.indexOf(tabId);
    if (at > current) at -= 1;
    dest.splice(current, 1);
    dest.splice(at, 0, tabId);
    return true;
  }
  detach(panes, tabId);
  dest.splice(at, 0, tabId);
  panes.shown[target] = tabId;
  panes.focused = target;
  collapseEmptyGroup(panes);
  panes.focused = groupOf(panes, tabId);
  return true;
}

// Show a tab on the left or right. Unsplit, it leaves its group for a new one on that side (and
// cannot, if it is the only tab). Split, it moves to the end of that side's group, or, already
// there, is shown.
function splitTab(panes, tabId, side) {
  const target = side === "left" ? 0 : 1;
  if (!isSplit(panes)) return moveTab(panes, tabId, target === 0 ? -1 : 1);
  if (groupOf(panes, tabId) === target) return showTab(panes, tabId);
  return moveTab(panes, tabId, target);
}

// Back to one group, left tabs first, showing the focused tab.
function unsplit(panes) {
  const keep = focusedTabId(panes);
  panes.groups = [allTabIds(panes)];
  panes.shown = [keep];
  panes.focused = 0;
}

function setRatio(panes, ratio) {
  if (Number.isFinite(ratio)) panes.ratio = Math.min(0.9, Math.max(0.1, ratio));
}

// The ratio that puts the divider's centre at `x` in a window `width` wide.
function ratioAt(x, width) {
  const available = width - DIVIDER_WIDTH;
  return available > 0 ? (x - DIVIDER_WIDTH / 2) / available : 0.5;
}

// Bounds for each pane (the tab it shows may be null), and for the divider between them, in a
// content area of `width` x `height` starting `top` pixels down.
function layout(panes, { width, height, top = 0 }) {
  const h = Math.max(0, height - top);
  if (!isSplit(panes)) {
    return { panes: [{ tabId: panes.shown[0], x: 0, y: top, width, height: h }], divider: null };
  }
  const available = Math.max(0, width - DIVIDER_WIDTH);
  const min = Math.min(MIN_PANE_WIDTH, Math.floor(available / 2));
  const left = Math.min(available - min, Math.max(min, Math.round(available * panes.ratio)));
  const rightX = left + DIVIDER_WIDTH;
  return {
    panes: [
      { tabId: panes.shown[0], x: 0, y: top, width: left, height: h },
      { tabId: panes.shown[1], x: rightX, y: top, width: Math.max(0, width - rightX), height: h },
    ],
    divider: { x: left, y: top, width: DIVIDER_WIDTH, height: h },
  };
}

module.exports = {
  DIVIDER_WIDTH,
  MIN_PANE_WIDTH,
  createPanes,
  isSplit,
  groupOf,
  focusedTabId,
  isShown,
  paneOf,
  paneName,
  allTabIds,
  addTab,
  showTab,
  focusPane,
  removeTab,
  moveTab,
  splitTab,
  unsplit,
  setRatio,
  ratioAt,
  layout,
};
