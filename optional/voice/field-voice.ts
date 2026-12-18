/**
 * Field voice: the Pi voice front end (voice.ts), anchored in a Field4 AI4 chat instead of Pi.
 *
 *   node field-voice.ts [--document NAME] [--box NAME|UID] [--listen] [--port 19092]
 *
 * Runs on the machine running Field4. It attaches to Field's websocket the way tools/field_backdoor.py
 * does, follows one box's AI4 chat, and presents it to voice.ts as if it were a Pi session: your speech
 * becomes a chat message (ai-assist, marked dictated), the streamed transcript becomes Pi's agent and
 * tool events (progress updates, the spoken reply), and an AI4 question row becomes a spoken choice.
 * voice.ts itself is loaded unchanged, so every PI_VOICE_* setting works here too, including remote
 * audio through voice_helper.py (PI_VOICE_AUDIO / PI_VOICE_TOKEN).
 *
 * Which chat: --box if given; otherwise the box whose AI4 chat panel is open (the most recently opened
 * one if several), else the last chat that changed. Which document: --document, else the one the Field
 * server on this machine was started with.
 *
 * Keys: space = push-to-talk (or mic on/off when hands-free), l = hands-free on/off, v = spoken replies
 * on/off, n = progress updates on/off, c = chimes on/off, r = repeat the last reply, b = list chats and
 * switch, q = quit.
 */
import { registerHooks } from "node:module";
import { execFileSync } from "node:child_process";

// voice.ts imports typebox only to describe Pi's ask_user tool, which AI4 doesn't use.
registerHooks({
	resolve(spec, ctx, next) {
		if (spec === "typebox")
			return {
				url: "data:text/javascript,const f=()=>({});export const Type=new Proxy({},{get:()=>f});",
				shortCircuit: true,
			};
		return next(spec, ctx);
	},
});

// ------------------------------------------------------------------ arguments

const argv = process.argv.slice(2);
const opt = (name: string) => {
	const i = argv.indexOf(`--${name}`);
	return i >= 0 ? argv[i + 1] : undefined;
};
const flag = (name: string) => argv.includes(`--${name}`);
if (flag("help") || flag("h")) {
	console.log("usage: node field-voice.ts [--document NAME] [--box NAME|UID] [--listen] [--port 19092]");
	process.exit(0);
}
const PORT = Number(opt("port") || process.env.FIELD_VOICE_PORT || 19092);
const DEBUG = !!process.env.PI_VOICE_DEBUG;

function serverDocument(): string {
	// The Field JVM's own command line says which document it was started on.
	try {
		const out = execFileSync("ps", ["-eo", "args"], { encoding: "utf8" });
		for (const line of out.split("\n"))
			if (/java/.test(line) && /--workspace/.test(line)) {
				const m = line.match(/--document\s+(\S+)/);
				if (m) return m[1];
			}
	} catch {}
	return "";
}
const SCRATCH = flag("scratch"); // testing: a throwaway document with one empty box
const DOCUMENT = SCRATCH ? "scratch" : opt("document") || process.env.FIELD_VOICE_DOCUMENT || serverDocument();
if (!DOCUMENT) {
	console.error("field-voice: couldn't tell which document Field has open; pass --document NAME");
	process.exit(1);
}

// ------------------------------------------------------------------ terminal UI

let statusLine = "";
const tty = process.stdout.isTTY;
function draw() {
	if (tty) process.stdout.write(`\r\x1b[2K${statusLine}`);
}
function say(line: string) {
	if (tty) process.stdout.write("\r\x1b[2K");
	console.log(line);
	draw();
}
const dbg = (...a: unknown[]) => process.env.FIELD_VOICE_TRACE && say(`· ${a.map((x) => (typeof x === "string" ? x : JSON.stringify(x))).join(" ")}`);

// ------------------------------------------------------------------ Field connection

type Msg = { name: string; uid?: string; originalName?: string; replyTo?: string; payload?: any };
let ws: WebSocket | null = null;
let seq = 0;
const waiting = new Map<string, (m: Msg) => void>();

function send(name: string, payload?: unknown, replyTo?: string) {
	ws?.send(JSON.stringify({ name, uid: `voice_${++seq}`, ...(replyTo ? { replyTo } : {}), ...(payload !== undefined ? { payload } : {}) }));
}
function call(name: string, payload: unknown, timeoutMs = 20000): Promise<Msg> {
	return new Promise((resolve, reject) => {
		const r = `reply_voice_${Date.now()}_${++seq}`;
		const t = setTimeout(() => {
			waiting.delete(r);
			reject(new Error(`${name}: no reply from Field`));
		}, timeoutMs);
		waiting.set(r, (m) => {
			clearTimeout(t);
			resolve(m);
		});
		send(name, payload, r);
	});
}

// ------------------------------------------------------------------ boxes and chats

type Box = { uid: string; name: string; props: Record<string, string>; panel?: { open?: boolean; property?: string }; panelAt: number };
const boxes = new Map<string, Box>();
const histories = new Map<string, string>(); // uid -> last transcript seen
let target: string | null = null;
let pinned = opt("box") || process.env.FIELD_VOICE_BOX || "";
let panelClock = 0;
let recent: string | null = null; // the chat you last opened or typed into, once attached
let attached = false;

function boxOf(uid: string): Box {
	let b = boxes.get(uid);
	if (!b) boxes.set(uid, (b = { uid, name: uid, props: {}, panelAt: 0 }));
	return b;
}
function setProp(uid: string, prop: string, value: string) {
	const b = boxOf(uid);
	b.props[prop] = value;
	if (prop === "name") b.name = value;
	if (prop === "ai4_chat_panel") {
		try {
			const was = b.panel?.open;
			b.panel = JSON.parse(value);
			if (b.panel?.open && !was) {
				b.panelAt = ++panelClock;
				if (attached) recent = uid;
			}
		} catch {}
		if (attached) choose();
	}
}
const label = (uid: string | null) => (uid ? `"${boxes.get(uid)?.name ?? uid}"` : "(none)");

function choose(changed?: string) {
	let next = target;
	if (pinned) {
		const p = pinned.toLowerCase();
		next = [...boxes.values()].find((b) => b.uid === pinned || b.name.toLowerCase() === p)?.uid ??
			[...boxes.values()].find((b) => b.uid.startsWith(pinned) || b.name.toLowerCase().includes(p))?.uid ?? null;
	} else if (recent) {
		next = recent;
	} else {
		const has = (b: Box) => (histories.get(b.uid) ? 1 : 0);
		const open = [...boxes.values()].filter((b) => b.panel?.open).sort((a, b) => has(b) - has(a) || b.panelAt - a.panelAt);
		if (open.length) next = open[0].uid;
		else if (changed) next = changed;
		else if (!next) next = [...histories.keys()].find((u) => histories.get(u)) ?? null;
	}
	if (next !== target) {
		target = next;
		say(`🎙  talking to ${label(target)}`);
		if (target) void adopt(target);
	}
}

// ------------------------------------------------------------------ transcript -> Pi events

type Block = { role: string; content: string };
const MARK = /^<<(you|ai|progress|progress-open|queued|summary)>>$/;
const QUESTION_TITLE = "Question for you · waiting for your answer";
const QUESTION_CHOICES = "Suggested answers:";
const STATUS_ONLY = /^(Starting AI conversation|Waiting for model|Completed|Writing a tool call|Reading your request|Thinking)/;

function parse(history: string): Block[] {
	const out: Block[] = [];
	let cur: Block | null = null;
	for (const line of history.split("\n")) {
		const m = line.match(MARK);
		if (m) {
			if (cur) out.push(cur);
			cur = { role: m[1], content: "" };
			continue;
		}
		if (!cur) cur = { role: "ai", content: "" };
		if (cur.role === "ai" && !cur.content && /^<<model:.*>>$/.test(line)) continue;
		cur.content += (cur.content ? "\n" : "") + line;
	}
	if (cur) out.push(cur);
	for (const b of out) b.content = b.content.replace(/^<<(source|at|run-model):.*>>\n?/gm, "").trim();
	// text before the first marker that is only metadata isn't a block
	return out.filter((b, i) => b.content || MARK.test(`<<${b.role}>>`) && (i > 0 || history.trimStart().startsWith("<<")));
}

const H: Record<string, (event: any, ctx: any) => any> = {};
function emit(name: string, event: any = {}) {
	const h = H[name];
	if (!h) return;
	Promise.resolve(h(event, ctx)).catch((e) => say(`voice: ${name}: ${e?.message ?? e}`));
}

let running = false;
let done = 0; // blocks of the target's transcript already turned into events
let lastAi = "";
let question = "";
let settleTimer: ReturnType<typeof setTimeout> | null = null;

const textMessage = (role: string, text: string) => ({ role, content: [{ type: "text", text }] });

/** Start following [uid]: its transcript so far is history, not news. */
async function adopt(uid: string) {
	try {
		const h = await call("ai-chat-history", { uid });
		histories.set(uid, String(h.payload?.history ?? ""));
		running = !!h.payload?.running;
	} catch {}
	const blocks = parse(histories.get(uid) ?? "");
	done = blocks.length - (running ? countOpenTail(blocks) : 0);
	lastAi = "";
	question = "";
	emit("session_start", {}); // relearn vocabulary from this chat
	if (running) emit("agent_start", {});
}
const countOpenTail = (blocks: Block[]) => {
	// while a turn runs, its blocks since the last <<you>> are still news
	let i = blocks.length - 1;
	while (i >= 0 && blocks[i].role !== "you") i--;
	return i >= 0 ? blocks.length - i : 0;
};

function onTranscript(uid: string, history: string) {
	dbg("chat", uid === target ? "target" : uid, history.length, JSON.stringify(history.slice(-80)));
	const before = histories.get(uid) ?? "";
	histories.set(uid, history);
	if (uid !== target) {
		// someone typed into another chat: follow it (unless you pinned one)
		const you = (t: string) => (t.match(/^<<you>>$/gm) ?? []).length;
		if (!pinned && (you(history) > you(before) || !target)) {
			recent = uid;
			choose(uid);
			if (target === uid) onTranscript(uid, history);
		}
		return;
	}
	const blocks = parse(history);
	if (blocks.length < done) done = 0; // cleared or rewound
	// Every block but the last is complete; the last one may still be streaming.
	const complete = blocks.length - 1;
	for (let i = done; i < blocks.length; i++) {
		const b = blocks[i];
		const last = i === blocks.length - 1;
		if (b.role === "progress-open" || (last && b.role === "ai")) break; // still growing
		if (last && b.role === "progress" && !/^(Completed|Question for you)/.test(b.content)) break;
		news(b);
		done = i + 1;
	}
	void complete;
	const tail = blocks[blocks.length - 1];
	if (running && tail && tail.role !== "progress-open") scheduleSettle(uid);
}

function news(b: Block) {
	dbg("news", b.role, JSON.stringify(b.content.slice(0, 80)));
	const title = b.content.split("\n")[0].trim();
	const body = b.content.split("\n").slice(1).join("\n").trim();
	switch (b.role) {
		case "you":
			if (!running) {
				running = true;
				lastAi = "";
				question = "";
				emit("agent_start", {});
			}
			emit("message_start", { message: textMessage("user", b.content) });
			break;
		case "ai":
			if (!b.content || b.content === lastAi) break; // a final rewrite can move a block we've had
			lastAi = b.content;
			emit("message_end", { message: textMessage("assistant", b.content) });
			break;
		case "progress":
			if (title === QUESTION_TITLE) {
				const q = body.split(QUESTION_CHOICES)[0].trim();
				const choices = (body.split(QUESTION_CHOICES)[1] ?? "").split("\n").map((l) => l.replace(/^\s*-\s*/, "").trim()).filter(Boolean);
				question = q + (choices.length ? `\n\nOptions:\n${choices.map((c, i) => `${i + 1}. ${c}`).join("\n")}` : "");
				break;
			}
			if (STATUS_ONLY.test(title)) break;
			{
				const m = title.match(/^(?:Running\s+)?(\S+)\s*(finished|failed)?(?:\s*\(([^)]*)\))?/);
				emit("tool_execution_end", {
					toolName: m?.[1] ?? title,
					isError: /fail|error/i.test(title),
					result: { content: [{ type: "text", text: [title, body].filter(Boolean).join(": ") }] },
				});
			}
			break;
	}
}

function scheduleSettle(uid: string) {
	if (settleTimer) clearTimeout(settleTimer);
	settleTimer = setTimeout(async () => {
		settleTimer = null;
		try {
			const h = await call("ai-chat-history", { uid });
			if (uid !== target || h.payload?.running) return;
			onTranscriptFinal(uid, String(h.payload?.history ?? ""));
		} catch {}
	}, 400);
}

function onTranscriptFinal(uid: string, history: string) {
	histories.set(uid, history);
	const blocks = parse(history);
	for (let i = done; i < blocks.length; i++) news(blocks[i]);
	done = blocks.length;
	if (!running) return;
	running = false;
	const reply = [lastAi, question].filter(Boolean).join("\n\n");
	// voice.ts speaks the text of the run's last assistant message
	if (question) emit("message_end", { message: textMessage("assistant", reply) });
	emit("agent_settled", { aborted: false });
}

// ------------------------------------------------------------------ the Pi API voice.ts sees

const flags: Record<string, boolean> = { listen: flag("listen"), voice: flag("voice") || flag("listen") };
const commands: Record<string, (args: string, ctx: any) => any> = {};
const shortcuts: Record<string, (ctx: any) => any> = {};
const statuses: Record<string, string> = {};

const ctx = {
	get cwd() {
		return process.cwd();
	},
	hasUI: true,
	isIdle: () => !running,
	abort: () => {
		// AI4 has no stop message yet; ask the running turn to wrap up instead.
		if (target) send("ai-assist", assist(target, "Stop now: leave things as they are and don't start anything new. Briefly say where you got to."));
	},
	ui: {
		notify: (text: string, level?: string) => say(level === "error" ? `✗ ${text}` : text),
		setStatus: (key: string, text?: string) => {
			if (text) statuses[key] = text;
			else delete statuses[key];
			statusLine = `${label(target)} · ${Object.values(statuses).join(" · ")}`;
			draw();
		},
		setWidget: (_key: string, lines?: string[]) => lines?.forEach((l) => say(l)),
	},
	sessionManager: {
		getBranch: () => {
			const out: any[] = [];
			if (!target) return out;
			const b = boxes.get(target);
			const prop = b?.panel?.property || "code";
			if (b?.props[prop]) out.push({ type: "message", message: textMessage("assistant", b.props[prop]) });
			for (const blk of parse(histories.get(target) ?? ""))
				if (blk.role === "ai") out.push({ type: "message", message: textMessage("assistant", blk.content) });
				else if (blk.role === "you") out.push({ type: "message", message: textMessage("user", blk.content) });
			return out;
		},
	},
};

function assist(uid: string, text: string) {
	const b = boxes.get(uid);
	const property = b?.panel?.property || "code";
	return {
		uid,
		prompt: b?.props[property] ?? "",
		startLine: 0,
		extraPrompt: text,
		property,
		kind: "general",
		images: [],
		dictated: true,
		queueIfBusy: true,
		delivery: "steer",
	};
}

const pi = {
	on: (name: string, h: (e: any, c: any) => any) => void (H[name] = h),
	registerFlag: () => {},
	getFlag: (name: string) => flags[name],
	registerShortcut: (key: string, o: { handler: (c: any) => any }) => void (shortcuts[key] = o.handler),
	registerCommand: (name: string, o: { handler: (a: string, c: any) => any }) => void (commands[name] = o.handler),
	registerTool: () => {},
	sendUserMessage: (text: string) => {
		if (!target) return say("✗ no chat to talk to yet: open an AI4 chat panel in Field, or press b");
		send("ai-assist", assist(target, text));
	},
};

// ------------------------------------------------------------------ start

const { default: voice } = await import("./voice.ts");
voice(pi as any);

function connect() {
	ws = new WebSocket(`ws://localhost:${PORT}/ws`);
	ws.onmessage = (ev) => {
		const m: Msg = JSON.parse(String(ev.data));
		const handle = (m: Msg) => {
			if (waiting.has(m.name) && m.originalName !== "agent-progress") {
				waiting.get(m.name)!(m);
				waiting.delete(m.name);
				return;
			}
			const name = m.originalName || m.name;
			const p = m.payload;
			if (name === "set-output" && p?.channel === "ai-chat" && p.uid) onTranscript(p.uid, String(p.value ?? ""));
			else if (name === "set-string" && p?.uid && p.property) setProp(p.uid, p.property, String(p.value ?? ""));
			if (["set-output", "output", "peer-output"].includes(m.name) || m.originalName === "output") ws?.send('{"name":"output-ack"}');
		};
		handle(m);
		if (m.name === "message-batch") for (const c of m.payload?.messages ?? []) handle(c);
	};
	ws.onopen = async () => {
		try {
			const r = await call("agent-open-document", { documentName: SCRATCH ? null : DOCUMENT, scratch: SCRATCH, username: "voice", readOnly: false, keepRunning: !SCRATCH }, 60000);
			if (SCRATCH) {
				const c = await call("agent-create-box", { name: "voice test", frame: { x: 100, y: 100, w: 300, h: 100 }, properties: {} });
				r.payload.boxes = [c.payload.box];
				pinned = c.payload.box.uid;
			}
			for (const b of r.payload?.boxes ?? []) {
				const box = boxOf(b.uid);
				box.name = b.name ?? b.uid;
				for (const [k, v] of Object.entries(b)) if (typeof v === "string") setProp(b.uid, k, v);
			}
			for (const b of boxes.values()) {
				try {
					const h = await call("ai-chat-history", { uid: b.uid });
					if (h.payload?.history) histories.set(b.uid, String(h.payload.history));
				} catch {}
			}
			attached = true;
			say(`field-voice: attached to "${DOCUMENT}" (${boxes.size} boxes, ${[...histories.values()].filter(Boolean).length} with chats)`);
			choose();
			const open = [...boxes.values()].filter((b) => b.panel?.open).length;
			if (!pinned && open > 1) say(`   ${open} chat panels are open: type in the one you want and I'll follow it, or press b to choose`);
			emit("session_start", {});
			ctx.ui.setStatus("voice", statuses.voice);
		} catch (e: any) {
			say(`✗ field-voice: ${e.message}`);
		}
	};
	ws.onclose = () => {
		say("field-voice: lost Field; retrying in 3 s");
		setTimeout(connect, 3000);
	};
	ws.onerror = () => {};
}
connect();

async function pickBox() {
	const chats = [...boxes.values()].filter((b) => histories.get(b.uid) || b.panel?.present);
	if (!chats.length) return say("no boxes with AI4 chats in this document yet");
	chats.forEach((b, i) => say(`  ${i + 1}. ${b.name}${b.uid === target ? "  ← current" : ""}`));
	say("  press a number to switch, 0 to follow the open chat panel");
	picking = chats;
}
let picking: Box[] | null = null;

function quit() {
	emit("session_shutdown", {});
	if (tty) process.stdout.write("\n");
	setTimeout(() => process.exit(0), 200);
}
process.on("SIGINT", quit);
process.on("SIGTERM", quit);

if (process.stdin.isTTY) {
	process.stdin.setRawMode(true);
	process.stdin.on("data", (d) => {
		const k = d.toString();
		if (picking && /^[0-9]$/.test(k)) {
			const n = Number(k);
			pinned = n === 0 ? "" : picking[n - 1]?.uid ?? pinned;
			picking = null;
			choose();
			return;
		}
		picking = null;
		const run = (c: string, a = "") => commands[c] && Promise.resolve(commands[c](a, ctx)).catch((e) => say(`✗ ${e.message}`));
		if (k === "\u0003" || k === "q") quit();
		else if (k === " ") Object.values(shortcuts)[0]?.(ctx);
		else if (k === "l") run("voice", "listen");
		else if (k === "v") run("voice");
		else if (k === "n") run("voice", "narrate");
		else if (k === "c") run("voice", "chimes");
		else if (k === "r") run("say-again");
		else if (k === "b") void pickBox();
		else if (k === "?" || k === "h")
			say("space talk · l hands-free · v spoken replies · n progress updates · c chimes · r repeat · b switch chat · q quit");
	});
}
say("field-voice: keys: space talk · l hands-free · v replies · n updates · c chimes · r repeat · b switch chat · q quit");
void dbg;
