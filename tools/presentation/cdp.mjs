// What the capture and rehearsal scripts share for driving Electron over its CDP endpoint.
// Uses Node's built-in fetch and WebSocket; loopback only is the caller's check.

export const pause = ms => new Promise(resolve => setTimeout(resolve, ms));

/** Poll `read` until `predicate` accepts its value and return that value. A failing read throws. */
export async function until(read, predicate, label, ms = 30000) {
  const deadline = Date.now() + ms;
  while (Date.now() < deadline) { const value = await read(); if (predicate(value)) return value; await pause(100); }
  throw Error(`Timed out: ${label}`);
}

/** Every socket `connect` has opened, for a script to close when it is done. */
export const sockets = [];

/**
 * Open a CDP session on one target from `/json/list`. `call` sends a protocol method and `evaluate`
 * returns the value of a JavaScript expression in the page, awaiting a promise; each gives up after
 * 30 seconds.
 */
export async function connect(target) {
  const socket = new WebSocket(target.webSocketDebuggerUrl); sockets.push(socket);
  await new Promise((resolve, reject) => { socket.addEventListener('open', resolve, {once: true}); socket.addEventListener('error', reject, {once: true}); });
  let sequence = 0;
  const pending = new Map();
  socket.addEventListener('message', event => {
    const message = JSON.parse(event.data); const request = pending.get(message.id); if (!request) return;
    pending.delete(message.id); clearTimeout(request.timer);
    if (message.error) request.reject(Error(message.error.message)); else request.resolve(message.result);
  });
  const call = (method, params = {}) => new Promise((resolve, reject) => {
    const id = ++sequence;
    const timer = setTimeout(() => { pending.delete(id); reject(Error(`CDP timeout: ${method} ${String(params.expression || '').slice(0, 180)}`)); }, 30000);
    pending.set(id, {resolve, reject, timer}); socket.send(JSON.stringify({id, method, params}));
  });
  return {close: () => socket.close(), call, evaluate: async expression => {
    const response = await call('Runtime.evaluate', {expression, awaitPromise: true, returnByValue: true});
    if (response.exceptionDetails) throw Error(response.exceptionDetails.exception?.description || response.exceptionDetails.text);
    return response.result.value;
  }};
}
