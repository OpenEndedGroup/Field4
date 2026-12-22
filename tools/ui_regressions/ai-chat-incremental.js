// A streaming reply reaches the panel as numbered changes to its end (`ai-chat-append`). The panel must show what
// a full render of the same transcript shows, touch only what changed, and ask for the chat again when a change
// is missing. The changes are made here, as the server would send them; no model is asked.
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
const check = (value, message) => { if (!value) throw new Error(message); };
const wait = async (fn, label) => {
    for (let i = 0; i < 200; i++) { if (fn()) return; await delay(50); }
    throw new Error(label);
};
const box = [...document.querySelectorAll('.box')].find(b => b.name === 'ChatIncremental');
check(box, 'fixture box');
const uid = box.uid;
window.openAiChatForBox(uid);
await wait(() => box.querySelector('.ai-chat-content')?.__aiChat, 'chat panel opens');
const container = box.querySelector('.ai-chat-content');
container.style.width = '700px'; container.style.height = '600px';
container.dispatchEvent(new MouseEvent('mouseup', {bubbles: true}));
await delay(500); // the panel's own first load of the saved chat
const messages = container.querySelector('.ai-chat-messages');

// About 47 MB of inline screenshots before the reply, like the chat this was written for.
const picture = index => {
    const c = document.createElement('canvas'); c.width = 320; c.height = 200;
    const g = c.getContext('2d'); g.fillStyle = `hsl(${index * 9} 60% 45%)`; g.fillRect(0, 0, 320, 200);
    return c.toDataURL('image/png') + 'A'.repeat(4 * 300_000);
};
const prefix = Array.from({length: 38}, (_, i) =>
    `<<you>>\nstage ${i}\n<<ai>>\nLooked.\n\n![look ${i}](${picture(i)})\n`).join('');
let seq = 0, turn = 'turn-1', tail = '<<ai>>\n';
const append = (next, options = {}) => {
    let keep = 0;
    while (keep < tail.length && keep < next.length && tail[keep] === next[keep]) keep++;
    const text = next.slice(keep);
    tail = next; seq++;
    if (!options.lose) window.aiChatAppend(uid, turn, seq, keep, text, !!options.done);
};
const start = () => window.aiChatUpdate(container, uid, prefix + tail, {turn, seq, prefixLength: prefix.length});
const lastTurn = () => [...messages.querySelectorAll('.ai-chat-turn')].at(-1);

start();
const firstUnits = [...messages.querySelectorAll('.ai-chat-unit')];
check(firstUnits.length >= 76, `earlier turns are shown (${firstUnits.length})`);

// Stream prose, a fence, a table and more prose, a few characters at a time.
const reply = 'First paragraph with `code`.\n\n```kotlin\nval a = 1\nval b = "two"\n```\n\n'
    + '| a | b |\n|---|---|\n| 1 | 2 |\n\nThen a closing paragraph, with [Field](afield://box/x) and **bold** text.\n\n- one\n- two';
const times = [];
let fence = null;
for (let at = 6; at < reply.length + 6; at += 6) {
    const before = performance.now();
    append('<<ai>>\n' + reply.slice(0, at));
    times.push(performance.now() - before);
    const now = lastTurn().querySelector('.ai-chat-code-block[data-fence-closed="true"]');
    if (fence) check(now === fence, 'a finished fence is kept, not rebuilt');
    fence = now;
}
check(fence?.querySelector('.hljs, [class*="hljs"]') || !window.hljs, 'the fence is highlighted');
check(firstUnits.slice(0, 76).every(unit => unit.isConnected), 'earlier turns are the same elements');
times.sort((a, b) => a - b);
const median = times[times.length >> 1];
check(median < 25, `an update takes ${median.toFixed(1)} ms after a 47 MB chat`);
const streamed = lastTurn().outerHTML;

// The same transcript drawn whole.
const whole = prefix + tail;
check(container.__aiChatHistory === whole, 'the panel holds the whole transcript');
window.aiChatUpdate(container, uid, '');
window.aiChatUpdate(container, uid, whole);
check(lastTurn().outerHTML === streamed, `streamed and whole renders differ:\n${streamed}\n${lastTurn().outerHTML}`);
check(!messages.querySelector('.ai-chat-markdown > div:not([class])'), 'no wrapper is left behind');

// A queued message below the reply, then a change that rewrites the reply's end.
start();
append('<<ai>>\nWorking\n<<progress-open>>\nRead box\n<<queued>>\nalso this\n');
check(messages.querySelector('.ai-chat-turn.queued'), 'a queued message shows');
append('<<ai>>\nWorking\n<<progress>>\nRead box finished (2 ms)\n<<ai>>\nAnswer');
check(!messages.querySelector('.ai-chat-turn.queued') && lastTurn().textContent.includes('Answer'), 'the reply moves on');

// The model is named above each message of a running reply; once done, only at the right of its tool-call line.
const model = '<<model:{"provider":"openai","requestedModel":"m1"}>>\n';
append(`<<ai>>\n${model}Working\n<<progress>>\nReadBoxRequest finished (2 ms)\na\n<<progress>>\nEditFileRequest finished (3 ms)\nb\n<<ai>>\n${model}Answer`);
const badge = () => getComputedStyle(lastTurn().querySelector('.ai-chat-model')).display;
const label = () => getComputedStyle([...messages.querySelectorAll('.ai-chat-round > summary')].at(-1), '::after').content;
check(badge() === 'block' && label() === 'none', `a running reply names its model above its messages (${badge()}, ${label()})`);
append(tail, {done: true});
check(badge() === 'none' && label().includes('m1 · OpenAI'), `a finished one on its tool-call line (${badge()}, ${label()})`);

// An old change is ignored; a lost one brings the server's own copy of the chat.
window.aiChatAppend(uid, turn, seq - 1, 0, 'stale');
check(lastTurn().textContent.includes('Answer'), 'a stale change is ignored');
append(tail + ' lost', {lose: true});
append(tail + ' next');
check(!messages.textContent.includes('next'), 'a change after a gap is not applied');
await wait(() => messages.textContent.includes('What the server saved'), 'the panel asked for the chat again');
check(!messages.textContent.includes('Answer'), 'and shows the server\'s copy');
return {ok: true, medianMs: Number(median.toFixed(2)), maxMs: Number(times.at(-1).toFixed(2)), updates: times.length};
