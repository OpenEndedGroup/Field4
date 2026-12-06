const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('fieldTabs', {
  ready() {
    ipcRenderer.send('field4-tabs-ready');
  },
  onState(callback) {
    if (typeof callback !== 'function') return;
    ipcRenderer.on('tabs-state', (_event, state) => callback(state));
  },
  activateTab(tabId) {
    ipcRenderer.send('field4-tabs-activate', tabId);
  },
  closeTab(tabId) {
    ipcRenderer.send('field4-tabs-close', tabId);
  },
  // Put a tab dragged in the strip before the tab now at `index` in pane group `group` (0 left, 1 right).
  moveTab(tabId, group, index) {
    ipcRenderer.send('field4-tabs-move', tabId, Number(group), Number(index));
  },
  // Show a tab on the 'left' or 'right' side, splitting the window if it is not split.
  splitTab(tabId, side) {
    ipcRenderer.send('field4-tabs-split', tabId, String(side));
  },
  // A tab was pressed ('start') or let go ('end'): while pressed, the strip covers the window.
  dragTab(phase) {
    ipcRenderer.send('field4-tabs-drag', String(phase));
  },
  tabMenu(tabId) {
    ipcRenderer.send('field4-tabs-menu', tabId);
  },
  // The split-view divider: phase 'start' | 'move' | 'end' while it is dragged (the main process
  // reads the cursor), or 'reset' to put it back in the middle.
  dragDivider(phase) {
    ipcRenderer.send('field4-tabs-divider', String(phase));
  },
  // Where the divider is drawn while it is dragged (the view then covers both panes), or null after.
  onDividerAt(callback) {
    if (typeof callback !== 'function') return;
    ipcRenderer.on('divider-at', (_event, at) => callback(at));
  },
  openWelcomeTab() {
    ipcRenderer.send('field4-tabs-open-welcome');
  },
  openRemoteTab(address) {
    return ipcRenderer.invoke('field4-tabs-open-remote', address);
  },
  discoverRemoteFields() {
    return ipcRenderer.invoke('field4-tabs-discover-remote');
  },
  revealTabs() {
    ipcRenderer.send('field4-tabs-reveal');
  },
  hideTabs() {
    ipcRenderer.send('field4-tabs-hide');
  },
  // Back (-1) / forward (+1) in the active page tab's history.
  navigate(direction) {
    ipcRenderer.send('field4-tabs-navigate', direction);
  },
  findQuery(text) {
    ipcRenderer.send('field4-tabs-find-query', String(text ?? ''));
  },
  findStep(forward) {
    ipcRenderer.send('field4-tabs-find-step', !!forward);
  },
  findClose() {
    ipcRenderer.send('field4-tabs-find-close');
  },
});
