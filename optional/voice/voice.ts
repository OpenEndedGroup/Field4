/**
 * pi voice — talk to Pi, hear it answer.
 *
 *   ctrl+space   start recording / stop and send (also silences speech)
 *   /voice       toggle spoken replies on/off   (start on with `pi --voice`)
 *   /say-again   repeat the last spoken reply
 *   /links       show links and files on offer
 *
 * Pipeline
 *   mic (sox `rec`) -> OpenAI transcription
 *   -> Luna "ear": drops ums/ahs, applies mid-sentence corrections, and routes:
 *        "stop"                     -> aborts the running turn
 *        "sure, open that"          -> opens the offered link/file locally
 *        "say that again"           -> repeats
 *        "the second one"           -> answers a pending question
 *        anything else              -> sent to the agent (steers it if it's mid-run)
 *   -> Pi does the work with its full toolset
 *   -> Luna "mouth": spoken version without paths/URLs/code; offers links;
 *      reads choices aloud
 *   -> OpenAI TTS (or macOS `say`)
 *
 * Also registers an `ask_user` tool so the model can ask a real multiple-choice
 * question: it's read aloud and shown as a picker; answer by voice or keyboard.
 *
 * Config (env):
 *   OPENAI_API_KEY        falls back to Pi's stored OpenAI key
 *   PI_VOICE_KEY          shortcut (default ctrl+space)
 *   PI_VOICE_LUNA_MODEL   default gpt-6-luna
 *   PI_VOICE_STT_MODEL    push-to-talk transcription, default gpt-transcribe
 *   PI_VOICE_TURNS        hands-free turn detection: local (default; level-based, then the
 *                         push-to-talk model) | server (OpenAI streaming, semantic)
 *   PI_VOICE_END_SILENCE  local: seconds of quiet that end a turn (default 1.1)
 *   PI_VOICE_VAD_LEVEL    local: minimum speech level, 0-1 RMS (default 0.006)
 *   PI_VOICE_RT_MODEL     server: streaming transcription, default gpt-transcribe
 *   PI_VOICE_EAGERNESS    server: end-of-turn eagerness: low | medium (default) | high | auto
 *   PI_VOICE_MIC          hands-free input: builtin (default) | airpods (any Bluetooth mic) | default | <device name>
 *   PI_VOICE_IDLE_MINUTES hands-free: turn the mic off after this long without speech (default 10, 0 = never)
 *   PI_VOICE_LANG         language you speak, ISO code (default en; "auto" to detect)
 *   PI_VOICE_TTS          openai (default) | say | none (text only)
 *   PI_VOICE_TTS_MODEL    default gpt-4o-mini-tts
 *   PI_VOICE_TTS_VOICE    reply voice, default marin (openai) / system voice (say)
 *   PI_VOICE_TTS_MOOD     how replies are spoken (plain-English instruction to the TTS model)
 *   PI_VOICE_SPEED        playback speed for all speech, pitch kept (default 1; 1.5 = 50% faster)
 *   PI_VOICE_NARRATE      on (default) | off: short spoken updates while Pi works
 *   PI_VOICE_NARRATE_GAP  minimum seconds between updates (default 10)
 *   PI_VOICE_ASIDE_VOICE  voice for the updates (default cedar)
 *   PI_VOICE_ASIDE_MOOD   how the updates are spoken
 *   PI_VOICE_ASIDE_VOLUME 0-1, updates' volume relative to replies (default 0.6)
 *   PI_VOICE_CHIMES       on (default) | off: soft sounds when a prompt is sent / you cut Pi off
 *   PI_VOICE_OPENER       command for files, e.g. "code -g" (default: open)
 *   PI_VOICE_WORDS        extra vocabulary file, one term per line (default ~/.config/pi-voice/words;
 *                         a project's .pi-voice-words is read too)
 *   PI_VOICE_TEST_WAV     use this file instead of the mic (testing)
 *   PI_VOICE_TEST_PCM     hands-free: stream this raw 24 kHz PCM file instead of the mic (testing)
 *   PI_VOICE_DEBUG        append a JSON log of each stage to this file
 *
 * Remote mode (Pi on another machine, mic/speakers on your laptop; see voice_helper.py):
 *   PI_VOICE_AUDIO        helper URL, e.g. http://my-laptop:7788
 *   PI_VOICE_TOKEN        the helper's token
 *   PI_VOICE_SSH_HOST     how the laptop reaches this machine over SSH, for opening
 *                         files in the laptop's editor (default: this hostname)
 */
import type { ExtensionAPI } from "@earendil-works/pi-coding-agent";
import { Type } from "typebox";
import { execFile, spawn, type ChildProcess } from "node:child_process";
import { appendFileSync, existsSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { homedir, hostname, tmpdir } from "node:os";
import { isAbsolute, join, resolve } from "node:path";

// ------------------------------------------------------------------ config

const env = process.env;
const CFG = {
	key: env.PI_VOICE_KEY || "ctrl+space",
	luna: env.PI_VOICE_LUNA_MODEL || "gpt-6-luna",
	stt: env.PI_VOICE_STT_MODEL || "gpt-transcribe",
	turns: (env.PI_VOICE_TURNS === "server" ? "server" : "local") as "local" | "server",
	endSilence: Number(env.PI_VOICE_END_SILENCE ?? 1.1),
	vadLevel: Number(env.PI_VOICE_VAD_LEVEL ?? 0.006),
	rtModel: env.PI_VOICE_RT_MODEL || "gpt-transcribe",
	eagerness: env.PI_VOICE_EAGERNESS || "medium",
	mic: env.PI_VOICE_MIC || "builtin",
	idleMinutes: Number(env.PI_VOICE_IDLE_MINUTES ?? 10),
	testPcm: env.PI_VOICE_TEST_PCM || "",
	lang: env.PI_VOICE_LANG === "auto" ? "" : env.PI_VOICE_LANG || "en",
	tts: (env.PI_VOICE_TTS || "openai") as "openai" | "say" | "none",
	ttsModel: env.PI_VOICE_TTS_MODEL || "gpt-4o-mini-tts",
	ttsVoice: env.PI_VOICE_TTS_VOICE || "",
	speed: Math.max(0.5, Math.min(3, Number(env.PI_VOICE_SPEED ?? 1) || 1)),
	replyMood:
		env.PI_VOICE_TTS_MOOD ||
		"Warm, relaxed and conversational, like a thoughtful colleague talking you through what they did. Natural pace, no announcer voice.",
	narrate: env.PI_VOICE_NARRATE !== "off",
	narrateGap: Number(env.PI_VOICE_NARRATE_GAP ?? 10),
	asideVoice: env.PI_VOICE_ASIDE_VOICE || "cedar",
	asideMood:
		env.PI_VOICE_ASIDE_MOOD ||
		"Quiet, low-key and a little quicker, like someone murmuring to themselves while they work. Soft, close, understated. Not performing for anyone.",
	asideVolume: Number(env.PI_VOICE_ASIDE_VOLUME ?? 0.6),
	chimes: env.PI_VOICE_CHIMES !== "off",
	opener: env.PI_VOICE_OPENER || "open",
	wordsFile: env.PI_VOICE_WORDS || join(homedir(), ".config/pi-voice/words"),
	testWav: env.PI_VOICE_TEST_WAV || "",
	debug: env.PI_VOICE_DEBUG || "",
	audio: (env.PI_VOICE_AUDIO || "").replace(/\/+$/, ""),
	token: env.PI_VOICE_TOKEN || "",
	sshHost: env.PI_VOICE_SSH_HOST || hostname().split(".")[0],
};

const LATIN_LANGS = new Set("en es fr de it pt nl sv da no nb fi pl cs sk hu ro tr id ms vi ca hr sl et lv lt sw tl".split(" "));

/** Call the laptop audio helper (remote mode). */
let helperFormats: Promise<string> | null = null;
/** mp3 unless the remote helper says it can only play wav (Linux sox without mp3, Windows). */
function ttsFormat(): Promise<string> {
	if (!CFG.audio) return Promise.resolve("mp3");
	helperFormats ??= fetch(`${CFG.audio}/health`, { headers: { Authorization: `Bearer ${CFG.token}` }, signal: AbortSignal.timeout(5000) })
		.then((r) => r.json())
		.then((j: any) => (Array.isArray(j.formats) && !j.formats.includes("mp3") ? "wav" : "mp3"))
		.catch(() => {
			helperFormats = null; // ask again next time
			return "mp3";
		});
	return helperFormats;
}

async function helper(path: string, body?: BodyInit, ctype = "application/octet-stream"): Promise<Response> {
	const res = await fetch(`${CFG.audio}${path}`, {
		method: "POST",
		headers: { Authorization: `Bearer ${CFG.token}`, "Content-Type": ctype },
		body,
		signal: AbortSignal.timeout(15000),
	});
	if (!res.ok) throw new Error(`audio helper ${path}: HTTP ${res.status} ${(await res.text()).slice(0, 120)}`);
	return res;
}

function log(stage: string, data: unknown) {
	if (CFG.debug) appendFileSync(CFG.debug, JSON.stringify({ t: new Date().toISOString(), stage, data }) + "\n");
}
const API = "https://api.openai.com/v1";
const URL_RE = /https?:\/\/[^\s)>\]`'"]+/g;

function apiKey(): string {
	if (env.OPENAI_API_KEY) return env.OPENAI_API_KEY;
	try {
		const auth = JSON.parse(readFileSync(join(homedir(), ".pi/agent/auth.json"), "utf8"));
		if (auth?.openai?.key) return auth.openai.key;
	} catch {}
	throw new Error("no OpenAI key: set OPENAI_API_KEY or log in to OpenAI in Pi");
}

// ------------------------------------------------------------------ Luna prompts

const EAR_PROMPT = `You sit between a person speaking to a coding agent and the agent itself. \
You receive a raw speech-to-text transcript. Work out what the person wants.

1. Clean the message for the agent:
   - Remove filler (um, uh, erm, ah, like, you know) and false starts.
   - When the speaker changes their mind mid-sentence ("use Postgres, no actually SQLite"), \
keep only the final intent ("use SQLite").
   - Fix mis-transcriptions. Speech-to-text doesn't know this project, so it turns its \
names into sound-alike words or spellings. When a word or phrase in the transcript \
sounds like a term in PROJECT VOCABULARY or the agent's reply and that fits, write the \
project's spelling: "Staxl hooks" / "staxel hooks" -> "StackSL hooks" if StackSL is in \
the vocabulary. Likewise fix real words that make no sense but sound like the fitting \
technical term ("a death bias as well as a gain" -> "a depth bias as well as a gain"). \
Leave words that already make sense alone.
   - Use exact names from the agent's written reply (branches, files, identifiers), \
not the spoken paraphrase: "the two point three branch" -> "release/2.3".
   - Otherwise keep their words, tone and every technical detail. Do not answer, \
summarise or add anything.
2. Pending question: if the agent asked something and the person answers it \
("the second one", "the Redis thing", "yes"), set choice to the option number \
(1-based, 0 if it isn't one of the options) and write message as an explicit, \
self-contained answer naming the option, e.g. "Option 2: use Redis for the cache." \
Keep any extra instructions they add.
3. Local requests, handled here and NOT sent to the agent:
   - "stop", "hold on, stop", "cancel that" while the agent is working -> stop = true.
   - Opening an offered link or file ("sure, open that", "open the PR", "show me both") \
-> matching ids in open_ids. "That"/"it" means the item most recently offered aloud \
(marked [offered]) unless context says otherwise.
   - Hearing the last reply again ("say that again", "what?") -> repeat = true.
   - Turning the microphone off ("stop listening", "pause listening", "mute", "go to sleep", \
"I'm done for now") -> mute = true. This is about the microphone, not the agent's work.
   - Nothing meaningful, or "never mind" -> everything empty.
   - Noise: speech-to-text turns coughs, breaths, clicks and background sound into \
junk such as a lone word, "Thank you.", "Thanks for watching!", "Bye." or text in a \
language the person isn't using. If the transcript doesn't plausibly fit the \
conversation, treat it as noise -> everything empty. Never pass it to the agent. \
But a short reply that fits is not noise: "okay", "sure", "yes", "no", "go ahead" or \
"two" answering a pending question is a real answer.
   A turn can mix: "open that and then run the tests" -> open_ids [1], message "Run the tests."
   If they refer to an offered item while asking the agent something \
("what's in that file?"), put the item's exact target in the message.

Fields:
- message: cleaned text for the agent, or "".
- choice: option number answered, or 0.
- open_ids: ids from the offered list to open locally.
- repeat: true only if they asked to hear the last reply again.
- stop: true only if they want the running agent stopped, or Pi to stop talking.
- mute: true only if they want the microphone turned off.
- incomplete: true only if the transcript ENDS cut off mid-thought and they are about \
to continue (it trails off: "So I think we should, um.", "and then"). Judge only how it \
ends: "So I think we should, um. Run the tests." ends complete, so it is not incomplete. \
A complete sentence, a short answer, or a command is never incomplete. When true, \
leave the other fields empty.
- ack: very short spoken acknowledgement for local actions ("Opening the issue."), else "".`;

const MOUTH_PROMPT = `You turn a coding agent's written reply into what a colleague would \
say out loud to someone who is listening, not reading, and pull out anything the \
listener might want to open or answer.

spoken:
- Keep the substance: what was done, found or is left, and any question or decision.
- Never read out code, file paths, URLs, hashes, command lines or test output. \
No markdown, lists or headings. Name files naturally ("the queue module").
- If a URL or file is something the listener would plausibly want to look at, say so \
briefly ("I can open the pull request if you want"). Offer at most two.
- If the agent asks the listener to choose, read the options aloud, numbered, each in \
a few words ("Option one, keep Postgres. Option two, move to SQLite."), then ask which. \
For a yes/no question just ask it. The question is always the very last thing said: \
put any offer to open something before it.
- Numbers only when they matter. Usually two to five sentences, plus any options.
- Never add anything that isn't in the reply: no new questions, no guesses. If the reply \
is already short and speakable, return it almost word for word.
- If ALREADY SAID WHILE WORKING is given, the listener heard those progress updates: \
don't repeat them, just give the outcome.

links: every URL and specific file path in the reply worth opening, most important first.
- label: short spoken-style name ("the pull request", "the queue module").
- target: the URL or path copied exactly from the reply (keep any :line suffix).
- offered: true if spoken offers to open it.

question: the question the agent is asking the listener, or "".
options: the choices offered, in order, or [] if it isn't a choice.
- label: how it was said aloud. text: the full option as the agent wrote it.`;

const NARRATOR_PROMPT = `You give short spoken progress updates while a coding agent works, so \
the person waiting knows where things stand without being told every step. You get their \
request, the updates already said aloud, and everything the agent has done since the last \
update: its tool calls, notes and thinking.

say: compress all of that into one short line, about eight words, first person, plain speech.
- Say what it amounts to, not the steps: the goal of what it's doing, or what it found. \
Ten file reads and a search become "Tracing where the trail depth gets clamped.", not \
"Reading the shader, then searching for clamp."
- A finding or decision beats an action: "Found it: the floor comes from the history pass." \
"The disparity range was capped at one; raising it."
- Rewrite in your own words, don't echo the agent's notes. Never read paths, code, \
commands, URLs or numbers that don't matter. Name things naturally ("the trail shader").
- Only what the activity shows. Don't guess results, don't ask questions.
- If it's the same kind of work as the last update, or nothing new, say "". Silence is \
better than "Still reading files."`;

/** A soft two-note or one-note chime as a WAV, so there's nothing extra to install. */
function chimeWav(notes: [number, number][], vol: number): Buffer {
	const rate = 24000;
	const total = notes.reduce((n, [, ms]) => n + ms, 0) + 250;
	const pcm = new Float32Array(Math.ceil((rate * total) / 1000));
	let start = 0;
	for (const [f, ms] of notes) {
		const s0 = Math.floor((rate * start) / 1000);
		const len = Math.floor((rate * (ms + 250)) / 1000);
		for (let i = 0; i < len && s0 + i < pcm.length; i++) {
			const t = i / rate;
			const env = Math.min(1, t / 0.006) * Math.exp(-t / 0.09); // quick attack, soft decay
			pcm[s0 + i] += env * (Math.sin(2 * Math.PI * f * t) + 0.25 * Math.sin(4 * Math.PI * f * t));
		}
		start += ms;
	}
	const b = Buffer.alloc(44 + pcm.length * 2);
	b.write("RIFF", 0);
	b.writeUInt32LE(36 + pcm.length * 2, 4);
	b.write("WAVEfmt ", 8);
	b.writeUInt32LE(16, 16);
	b.writeUInt16LE(1, 20);
	b.writeUInt16LE(1, 22);
	b.writeUInt32LE(rate, 24);
	b.writeUInt32LE(rate * 2, 28);
	b.writeUInt16LE(2, 32);
	b.writeUInt16LE(16, 34);
	b.write("data", 36);
	b.writeUInt32LE(pcm.length * 2, 40);
	for (let i = 0; i < pcm.length; i++) b.writeInt16LE(Math.round(Math.max(-1, Math.min(1, pcm[i] * vol)) * 32767), 44 + i * 2);
	return b;
}
const CHIMES = {
	sent: chimeWav([[880, 70], [1175, 110]], 0.16), // gentle rising: "got it, sent"
	stop: chimeWav([[784, 70], [587, 110]], 0.14), // gentle falling: "stopped"
};

const obj = (props: Record<string, any>) => ({
	type: "object",
	additionalProperties: false,
	required: Object.keys(props),
	properties: props,
});
const S = { type: "string" };
const EAR_SCHEMA = obj({
	message: S,
	choice: { type: "integer" },
	open_ids: { type: "array", items: { type: "integer" } },
	repeat: { type: "boolean" },
	stop: { type: "boolean" },
	mute: { type: "boolean" },
	incomplete: { type: "boolean" },
	ack: S,
});
const NARRATOR_SCHEMA = obj({ say: S });
const MOUTH_SCHEMA = obj({
	spoken: S,
	links: { type: "array", items: obj({ label: S, target: S, offered: { type: "boolean" } }) },
	question: S,
	options: { type: "array", items: obj({ label: S, text: S }) },
});

type Link = { label: string; target: string; offered?: boolean };
type Option = { label: string; text: string };
type Ear = { message: string; choice: number; open_ids: number[]; repeat: boolean; stop: boolean; mute: boolean; incomplete: boolean; ack: string };
type Mouth = { spoken: string; links: Link[]; question: string; options: Option[] };

async function luna<T>(name: string, instructions: string, input: string, schema: object): Promise<T> {
	const res = await fetch(`${API}/responses`, {
		method: "POST",
		headers: { Authorization: `Bearer ${apiKey()}`, "Content-Type": "application/json" },
		body: JSON.stringify({
			model: CFG.luna,
			instructions,
			input,
			reasoning: { effort: "none" },
			store: false,
			text: { format: { type: "json_schema", name, schema, strict: true } },
		}),
	});
	if (!res.ok) throw new Error(`Luna HTTP ${res.status}: ${(await res.text()).slice(0, 200)}`);
	const r: any = await res.json();
	const texts: string[] = (r.output ?? [])
		.filter((o: any) => o.type === "message")
		.flatMap((o: any) => o.content ?? [])
		.filter((c: any) => c.type === "output_text")
		.map((c: any) => c.text);
	// The model sometimes adds a plain-text message before the structured one: use the last that parses.
	for (const t of [...texts].reverse()) {
		try {
			return JSON.parse(t) as T;
		} catch {}
	}
	return JSON.parse(texts.join("")) as T;
}

// ------------------------------------------------------------------ fallbacks

function prestrip(text: string): string {
	return text
		.replace(/```[\s\S]*?```/g, " (code omitted) ")
		.replace(URL_RE, "a link")
		.replace(/`([^`]*)`/g, (_m, s: string) => (s.includes("/") ? s.split("/").pop()! : s))
		.replace(/^\s*[#>*\-]+\s*/gm, "")
		.replace(/[*_]{1,2}([^*_]+)[*_]{1,2}/g, "$1")
		.replace(/\n{2,}/g, "\n")
		.trim();
}

const regexLinks = (t: string): Link[] =>
	[...t.matchAll(URL_RE)].map((m) => ({ label: "a link", target: m[0].replace(/[.,;:]+$/, ""), offered: false }));

function textOf(message: any): string {
	const c = message?.content;
	if (typeof c === "string") return c;
	if (Array.isArray(c)) return c.filter((p: any) => p?.type === "text").map((p: any) => p.text).join("\n");
	return "";
}

const NUM = ["one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"];

// ------------------------------------------------------------------ extension

export default function voice(pi: ExtensionAPI) {
	const workdir = mkdtempSync(join(tmpdir(), "pi-voice-"));

	let enabled = false; // speak replies
	let rec: ChildProcess | "remote" | null = null;
	let remotePlaying = false;
	let remoteUntil = 0; // when remote playback should end (the helper doesn't report it)
	let remoteLeft = 0; // ms left when paused
	let busy = false; // transcribing / routing
	let player: ChildProcess | null = null;
	let speakGen = 0;

	let runText = ""; // last assistant text in the current run
	let lastFull = "";
	let lastSpoken = "";
	let offers: Link[] = [];
	let pending: { question: string; options: Option[] } = { question: "", options: [] };
	let ask: { question: string; options: Option[]; answer: (s: string) => void } | null = null;

	// hands-free
	let handsFree = false; // mode: listening replaces push-to-talk
	let micOn = false;
	let mic: { kill: () => void } | null = null;
	let micAbort: AbortController | null = null;
	let micDevice: string | null = null; // resolved device name, "" = system default
	let rt: any = null; // WebSocket to the transcription session
	let rtReady = false;
	let reconnects = 0;
	let preBuf: Buffer[] = []; // audio captured before the session is ready
	let pcmBuf = Buffer.alloc(0);
	let userTalking = false;
	let wasPlayingAtStart = false;
	let idleTimer: ReturnType<typeof setTimeout> | null = null;
	let hctx: any = null; // latest ctx, for events that arrive on their own
	let chain: Promise<void> = Promise.resolve();
	let held = false; // playback paused because the user started talking
	let holdTimer: ReturnType<typeof setTimeout> | null = null;
	let lastSaid = ""; // last text handed to TTS, for echo detection
	let fragment = ""; // hands-free: a turn that trailed off, waiting for the rest
	let narrate = CFG.narrate;
	let chimes = CFG.chimes;
	let runGen = 0; // bumps at each run start/end so stale updates are dropped
	let running = false;
	let runStartAt = 0;
	let lastNarrateAt = 0;
	let narrating = false;
	let activity: string[] = []; // agent activity not yet narrated
	let narrated: string[] = []; // updates said aloud during this run
	let lastPrompt = "";
	let narrateTimer: ReturnType<typeof setInterval> | null = null;
	let fragmentTimer: ReturnType<typeof setTimeout> | null = null;

	pi.registerFlag("voice", { description: "Start with spoken replies on", type: "boolean", default: false });
	pi.registerFlag("listen", { description: "Start hands-free (always listening, replies spoken)", type: "boolean", default: false });

	// ---------------------------------------------------------------- status

	function idleStatus(): string {
		if (handsFree) return micOn ? `🎙 listening${enabled ? " · 🔊" : ""} · ${CFG.key} to mute` : `🎙 mic off · ${CFG.key} to listen`;
		return enabled ? `🔊 voice · ${CFG.key} to talk` : `🎙 ${CFG.key} to talk`;
	}
	const status = (ctx: any, s?: string) => ctx?.ui.setStatus("voice", s ?? idleStatus());

	// ---------------------------------------------------------------- speech out

	const isPlaying = () =>
		!!(player && player.exitCode === null) || (!!CFG.audio && remotePlaying && (held || Date.now() < remoteUntil));

	function stopSpeaking() {
		speakGen++;
		if (holdTimer) clearTimeout(holdTimer);
		const wasHeld = held;
		held = false;
		if (player && player.exitCode === null) {
			player.kill();
			if (wasHeld) player.kill("SIGCONT"); // a stopped process only acts on SIGTERM once continued
		}
		player = null;
		if (CFG.audio && remotePlaying) {
			remotePlaying = false;
			helper("/stop").catch(() => {});
		}
	}

	/** The user started talking over playback: pause it until we know whether they meant it. */
	function holdSpeech() {
		if (held || !isPlaying()) return;
		held = true;
		if (player && player.exitCode === null) player.kill("SIGSTOP");
		else if (CFG.audio) {
			remoteLeft = Math.max(0, remoteUntil - Date.now());
			helper("/pause").catch(() => {});
		}
		holdTimer = setTimeout(() => held && stopSpeaking(), 20000);
	}

	/** Resume paused playback (it was a cough), or drop it (they said something real). */
	function releaseSpeech(resume: boolean) {
		if (!held) return;
		if (!resume) return stopSpeaking();
		held = false;
		if (holdTimer) clearTimeout(holdTimer);
		if (player && player.exitCode === null) player.kill("SIGCONT");
		else if (CFG.audio) {
			remoteUntil = Date.now() + remoteLeft;
			helper("/resume").catch(() => {});
		}
	}

	/** A soft sound that doesn't interrupt speech. */
	function chime(name: keyof typeof CHIMES) {
		if (!chimes) return;
		if (CFG.audio) return void helper("/chime", CHIMES[name], "audio/wav").catch(() => {});
		const file = join(workdir, `chime-${name}.wav`);
		if (!existsSync(file)) writeFileSync(file, CHIMES[name]);
		spawn("afplay", [file], { stdio: "ignore" });
	}

	async function speak(text: string, kind: "reply" | "aside" = "reply") {
		stopSpeaking();
		const gen = speakGen;
		if (!text.trim() || CFG.tts === "none") return;
		lastSaid = text;
		const aside = kind === "aside";
		const volume = aside ? Math.max(0, Math.min(1, CFG.asideVolume)) : 1;
		if (micOn) bumpIdle();
		try {
			if (CFG.tts === "openai") {
				const res = await fetch(`${API}/audio/speech`, {
					method: "POST",
					headers: { Authorization: `Bearer ${apiKey()}`, "Content-Type": "application/json" },
					body: JSON.stringify({
						model: CFG.ttsModel,
						voice: aside ? CFG.asideVoice : CFG.ttsVoice || "marin",
						input: text,
						instructions: aside ? CFG.asideMood : CFG.replyMood,
						response_format: await ttsFormat(),
					}),
				});
				if (!res.ok) throw new Error(`TTS HTTP ${res.status}`);
				if (CFG.audio) {
					const mp3 = await res.arrayBuffer();
					const wav = (await ttsFormat()) === "wav";
					if (gen !== speakGen) return;
					remotePlaying = true;
					// how long it will play: OpenAI's mp3 is 128 kbps, its wav 24 kHz 16-bit mono
					const ms = wav ? ((mp3.byteLength - 44) / 48000) * 1000 : (mp3.byteLength * 8) / 128;
					remoteUntil = Date.now() + ms / CFG.speed + 300;
					await helper(`/play?volume=${volume}&speed=${CFG.speed}`, mp3, wav ? "audio/wav" : "audio/mpeg");
					if (userTalking) holdSpeech();
					return;
				}
				const file = join(workdir, `speech-${gen}.mp3`);
				writeFileSync(file, Buffer.from(await res.arrayBuffer()));
				if (gen !== speakGen) return; // interrupted while fetching
				player = spawn("afplay", ["-v", String(volume), ...(CFG.speed !== 1 ? ["-r", String(CFG.speed), "-q", "1"] : []), file], { stdio: "ignore" });
				if (userTalking) holdSpeech();
				return;
			}
		} catch {
			if (gen !== speakGen) return;
		}
		if (CFG.audio) {
			remotePlaying = true;
			remoteUntil = Date.now() + (text.length * 70) / CFG.speed + 500; // rough speaking time
			log("say-fallback", { remote: true });
			const v = CFG.tts === "say" && CFG.ttsVoice ? `&voice=${encodeURIComponent(CFG.ttsVoice)}` : "";
			await helper(`/say?speed=${CFG.speed}${v}`, text, "text/plain; charset=utf-8").catch(() => {});
			return;
		}
		const args = CFG.ttsVoice && CFG.tts === "say" ? ["-v", CFG.ttsVoice] : [];
		if (CFG.speed !== 1) args.push("-r", String(Math.round(180 * CFG.speed)));
		args.push(text);
		player = spawn("say", args, { stdio: "ignore" });
	}

	// ---------------------------------------------------------------- speech in

	async function startRecording(ctx: any) {
		stopSpeaking();
		if (CFG.audio) {
			try {
				await helper("/rec/start");
				rec = "remote";
			} catch (e: any) {
				ctx.ui.notify(`voice: can't reach the audio helper (${e.message})`, "error");
				return;
			}
		} else if (CFG.testWav) {
			rec = spawn("sleep", ["3600"]); // placeholder process; file comes from PI_VOICE_TEST_WAV
		} else {
			rec = spawn("rec", ["-q", "-c", "1", "-r", "16000", "-b", "16", join(workdir, "utterance.wav")], {
				stdio: "ignore",
			});
			rec.on("error", (e) => ctx.ui.notify(`voice: can't record (${e.message}); is sox installed?`, "error"));
		}
		status(ctx, `● recording — ${CFG.key} to send`);
	}

	async function stopRecording(): Promise<string> {
		const p = rec!;
		rec = null;
		if (p === "remote") {
			const res = await helper("/rec/stop");
			const file = join(workdir, "utterance.wav");
			writeFileSync(file, Buffer.from(await res.arrayBuffer()));
			return file;
		}
		await new Promise<void>((done) => {
			if (p.exitCode !== null) return done();
			p.once("exit", () => done());
			p.kill("SIGTERM");
		});
		return CFG.testWav || join(workdir, "utterance.wav");
	}

	/** Duration and peak level of a 16-bit PCM WAV, to skip clicks and silence without an API call. */
	function wavStats(file: string): { secs: number; peak: number } | null {
		try {
			const b = readFileSync(file);
			if (b.toString("ascii", 0, 4) !== "RIFF") return null;
			let off = 12, rate = 16000, ch = 1, bits = 16;
			while (off + 8 <= b.length) {
				const id = b.toString("ascii", off, off + 4);
				const size = b.readUInt32LE(off + 4);
				if (id === "fmt ") {
					ch = b.readUInt16LE(off + 10);
					rate = b.readUInt32LE(off + 12);
					bits = b.readUInt16LE(off + 22);
				} else if (id === "data") {
					if (bits !== 16) return null;
					const end = Math.min(b.length, off + 8 + size);
					let peak = 0;
					for (let i = off + 8; i + 1 < end; i += 2) peak = Math.max(peak, Math.abs(b.readInt16LE(i)));
					return { secs: (end - off - 8) / (rate * ch * 2), peak: peak / 32768 };
				}
				off += 8 + size + (size & 1);
			}
		} catch {}
		return null;
	}

	async function transcribe(file: string): Promise<{ text: string; languages: string[] }> {
		const form = new FormData();
		form.append("file", new Blob([readFileSync(file)], { type: "audio/wav" }), "speech.wav");
		form.append("model", CFG.stt);
		if (CFG.lang) form.append("language", CFG.lang);
		const words = vocabulary(40);
		if (words.length) form.append("prompt", `Vocabulary: ${words.join(", ")}.`);
		const res = await fetch(`${API}/audio/transcriptions`, {
			method: "POST",
			headers: { Authorization: `Bearer ${apiKey()}` },
			body: form,
		});
		if (!res.ok) throw new Error(`transcription HTTP ${res.status}: ${(await res.text()).slice(0, 200)}`);
		const j: any = await res.json();
		return { text: j.text?.trim() ?? "", languages: (j.languages ?? []).map((l: any) => l.code) };
	}

	// ---------------------------------------------------------------- the ear

	function describeOffers(): string {
		if (!offers.length) return "(none)";
		return offers.map((l, i) => `${i + 1}: ${l.label} -> ${l.target}${l.offered ? "  [offered]" : ""}`).join("\n");
	}

	function describePending(): string {
		const p = ask ?? pending;
		if (!p.question && !p.options.length) return "(none)";
		const opts = p.options.map((o, i) => `  ${i + 1}. ${o.text}`).join("\n");
		return `${p.question || "(choice)"}${opts ? "\n" + opts : ""}`;
	}

	async function hear(transcript: string, agentBusy: boolean): Promise<Ear> {
		const input = [
			`AGENT IS CURRENTLY: ${agentBusy ? "working" : "idle"}`,
			`PROJECT VOCABULARY (exact spellings):\n${vocabulary(150).join(", ") || "(none yet)"}`,
			`AGENT'S LAST WRITTEN REPLY (for exact names):\n${(lastFull || "(nothing yet)").slice(-6000)}`,
			`WHAT WAS SPOKEN ALOUD:\n${lastSpoken || "(nothing yet)"}`,
			`PENDING QUESTION:\n${describePending()}`,
			`OFFERED LINKS AND FILES (id: label -> target):\n${describeOffers()}`,
			`TRANSCRIPT:\n${transcript}`,
		].join("\n\n");
		const r = await luna<Ear>("ear", EAR_PROMPT, input, EAR_SCHEMA);
		r.open_ids = (r.open_ids ?? []).filter((i) => i >= 1 && i <= offers.length);
		log("ear", { transcript, pending: describePending(), intent: r });
		return r;
	}

	function openTarget(target: string, cwd: string, ctx: any) {
		if (CFG.audio) return void openRemote(target, cwd, ctx);
		if (/^https?:\/\//.test(target)) {
			spawn("open", [target], { stdio: "ignore", detached: true }).unref();
			return;
		}
		const m = target.match(/^(.*?):(\d+)(?::\d+)?$/);
		const path = m ? m[1] : target;
		const line = m ? m[2] : null;
		const abs = isAbsolute(path) ? path : resolve(cwd, path.replace(/^~(?=\/)/, homedir()));
		if (!existsSync(abs)) {
			ctx.ui.notify(`voice: can't find ${abs}`, "warning");
			return;
		}
		const [cmd, ...rest] = CFG.opener.split(/\s+/);
		const arg = line && rest[rest.length - 1] === "-g" ? `${abs}:${line}` : abs;
		spawn(cmd, [...rest, arg], { stdio: "ignore", detached: true }).unref();
	}

	/** Remote mode: URLs open in the laptop's browser; files in its editor over SSH. */
	async function openRemote(target: string, cwd: string, ctx: any) {
		let req: object;
		if (/^https?:\/\//.test(target)) req = { url: target };
		else {
			const m = target.match(/^(.*?):(\d+)(?::\d+)?$/);
			const path = m ? m[1] : target;
			const abs = isAbsolute(path) ? path : resolve(cwd, path.replace(/^~(?=\/)/, homedir()));
			if (!existsSync(abs)) return ctx.ui.notify(`voice: can't find ${abs}`, "warning");
			req = { host: CFG.sshHost, path: abs, line: m ? parseInt(m[2], 10) : null };
		}
		try {
			await helper("/open", JSON.stringify(req), "application/json");
		} catch (e: any) {
			ctx.ui.notify(`voice: ${e.message}`, "warning");
		}
	}

	/** Why a transcript is probably noise, or "" if it looks like speech. */
	function noiseReason(raw: string, languages: string[] = []): string {
		if (/^[\p{P}\p{S}\s]*$/u.test(raw)) return "nothing said";
		if (CFG.lang && languages.length && !languages.some((l) => l.toLowerCase().startsWith(CFG.lang))) return `heard ${languages.join("/")}, not ${CFG.lang}`;
		// Coughs and clicks often come back as a word in some other script, even with the language set.
		if (LATIN_LANGS.has(CFG.lang) && !/\p{Script=Latin}/u.test(raw)) return `not ${CFG.lang}`;
		return "";
	}

	/** Without headphones the mic hears Pi talking; drop transcripts that are mostly its own words. */
	function isEcho(raw: string): boolean {
		const words = (t: string) => t.toLowerCase().match(/[\p{L}\p{N}']+/gu) ?? [];
		const heard = words(raw);
		if (heard.length < 5) return false;
		const said = new Set(words(lastSaid));
		return heard.filter((w) => said.has(w)).length / heard.length >= 0.85;
	}

	async function handleUtterance(raw: string, ctx: any, languages: string[] = [], opts: { stitch?: boolean } = {}) {
		if (fragmentTimer) clearTimeout(fragmentTimer);
		fragmentTimer = null;
		if (fragment) {
			raw = `${fragment} ${raw}`;
			fragment = "";
		}
		const noise = noiseReason(raw, languages);
		if (noise) {
			log("stt", { dropped: raw, why: noise });
			releaseSpeech(true);
			return void ctx.ui.notify(`voice: ignored "${raw}" (${noise}; noise?)`, "info");
		}
		ctx.ui.notify(`heard: ${raw}`, "info");
		const agentBusy = !ctx.isIdle();
		let intent: Ear;
		try {
			status(ctx, "… understanding");
			intent = await hear(raw, agentBusy);
		} catch (e: any) {
			ctx.ui.notify(`voice: Luna failed (${e.message}); sending as heard`, "warning");
			intent = { message: raw, choice: 0, open_ids: [], repeat: false, stop: false, mute: false, incomplete: false, ack: "" };
		} finally {
			status(ctx);
		}

		if (opts.stitch && intent.incomplete) {
			// They paused mid-thought: hold it and join it to whatever they say next.
			fragment = raw;
			status(ctx, "● go on…");
			fragmentTimer = setTimeout(() => {
				const f = fragment;
				fragment = "";
				if (f) chain = chain.then(() => handleUtterance(f, ctx, [], {})).catch(() => {});
			}, 5000);
			return;
		}
		const message0 = (intent.message || "").trim();
		if (!message0 && !intent.choice && !intent.open_ids.length && !intent.repeat && !intent.stop && !intent.mute) {
			releaseSpeech(true); // a cough or stray sound: carry on talking
			return void ctx.ui.notify("voice: ignored (noise or nothing to send)", "info");
		}
		const cutOff = held; // they talked over Pi
		releaseSpeech(false); // they said something real: stop talking over them
		let sent = false;

		if (intent.mute) {
			if (handsFree && micOn) stopListening(ctx, `voice: mic off · ${CFG.key} to listen again`);
			if (!message0) return;
		}
		if (intent.stop) {
			chime("stop");
			if (agentBusy) {
				ctx.abort();
				void speak(intent.ack || "Stopped.");
			}
			return;
		}
		for (const i of intent.open_ids) {
			const item = offers[i - 1];
			ctx.ui.notify(`↗ opening ${item.label}`, "info");
			openTarget(item.target, ctx.cwd, ctx);
		}
		if (intent.repeat && lastSpoken) void speak(lastSpoken);

		const message = (intent.message || "").trim();

		// answering a live ask_user tool call
		if (ask && (intent.choice > 0 || message)) {
			const opt = ask.options[intent.choice - 1];
			ask.answer(opt ? `User chose option ${intent.choice}: ${opt.text}${message && !message.startsWith("Option") ? `. They added: ${message}` : ""}` : `User answered: ${message}`);
			chime("sent");
			return;
		}

		if (!message) {
			if (cutOff) chime("stop");
			if (intent.open_ids.length && intent.ack) void speak(intent.ack);
			return;
		}
		if (intent.ack && intent.open_ids.length) void speak(intent.ack);
		pending = { question: "", options: [] };
		chime("sent");
		voiced.add(message.trim());
		if (ctx.isIdle()) pi.sendUserMessage(message);
		else pi.sendUserMessage(message, { deliverAs: "steer" });
	}

	// ---------------------------------------------------------------- project vocabulary
	// Names this project uses (StackSL, keyframe lanes, ...), so the ear can turn sound-alike
	// mis-transcriptions ("Staxl") back into them. Learned from the agent's prose, the files it
	// touches and what you type; plus optional word lists you write yourself.

	const vocab = new Map<string, { n: number; forms: Map<string, number> }>();
	const voiced = new Set<string>(); // messages we sent from speech: not trusted as vocabulary
	let dict: Set<string> | null = null;
	const CODE_WORDS = new Set(
		"const let var func async await args bool int str impl struct enum def src lib utf json yaml toml http https www com org html css api url cli npm git repo config params stdout stderr todo etc kotlin java python typescript javascript gradle println printf null true false void self this return import export class tmp jpg png jpeg svg txt pdf mp3 wav doesn didn isn wasn".split(" "),
	);

	function common(w: string): boolean {
		if (!dict) {
			dict = new Set();
			for (const f of ["/usr/share/dict/words", "/usr/share/dict/american-english", "/usr/share/dict/british-english"]) {
				try {
					for (const x of readFileSync(f, "utf8").split("\n")) dict.add(x.trim().toLowerCase());
				} catch {}
			}
		}
		const l = w.toLowerCase();
		if (CODE_WORDS.has(l) || dict.has(l)) return true;
		return [/s$/, /es$/, /ed$/, /ing$/, /er$/, /ly$/].some((re) => re.test(l) && dict!.has(l.replace(re, "")));
	}

	function learn(text: string, weight = 1) {
		if (!text) return;
		for (const m of text.matchAll(/[A-Za-z][A-Za-z0-9'’]{2,30}/g)) {
			const w = m[0].replace(/['’]s$/, "");
			if (/['’]/.test(w) || w.length < 3) continue; // contractions
			const mixed = /[a-z]/.test(w) && /[A-Z]/.test(w.slice(1)); // StackSL, OKLab, disparityGain
			const caps = /^[A-Z][A-Z0-9]*$/.test(w);
			if (common(w) && !mixed) continue; // ordinary words, also in CAPS
			if (caps && w.length > 6) continue; // SCREAMING_CONSTANTS
			if (/\d/.test(w) && (w.length <= 5 || /^[a-f0-9]+$/i.test(w))) continue; // hashes, ids, f51
			if (/^[a-f]{4,8}$/.test(w)) continue; // hex fragments of ids (fbfc)
			const k = w.toLowerCase();
			const e = vocab.get(k) ?? { n: 0, forms: new Map() };
			e.n += weight;
			e.forms.set(w, (e.forms.get(w) ?? 0) + weight);
			vocab.set(k, e);
		}
	}

	function learnPaths(args: any) {
		if (!args || typeof args !== "object") return;
		for (const [k, v] of Object.entries(args))
			if (typeof v === "string" && /path|file|dir|cwd|pattern|glob/i.test(k)) learn(v.replace(/[\/._-]+/g, " "), 2);
	}

	function learnMessage(m: any, trustUser: boolean) {
		if (m?.role === "assistant") {
			learn(textOf(m));
			if (Array.isArray(m.content))
				for (const p of m.content) if (p?.type === "toolCall" || p?.type === "tool_use") learnPaths(p.arguments ?? p.input);
		} else if (m?.role === "user" && trustUser) {
			const t = textOf(m);
			if (!voiced.has(t.trim())) learn(t, 2);
		}
	}

	function manualWords(cwd?: string): string[] {
		const out: string[] = [];
		for (const f of [CFG.wordsFile, cwd && join(cwd, ".pi-voice-words")])
			if (f && existsSync(f))
				for (const line of readFileSync(f, "utf8").split("\n")) {
					const w = line.replace(/#.*/, "").trim();
					if (w) out.push(w);
				}
		return out;
	}

	/** Most-used project terms, each in its most common spelling, manual words first. */
	function vocabulary(max: number): string[] {
		const manual = manualWords(hctx?.cwd);
		const seen = new Set(manual.map((w) => w.toLowerCase()));
		const learned = [...vocab.entries()]
			.filter(([k, e]) => e.n >= 2 && !seen.has(k))
			.sort((a, b) => b[1].n - a[1].n)
			.map(([, e]) => [...e.forms.entries()].sort((a, b) => b[1] - a[1])[0][0]);
		return [...manual, ...learned].slice(0, max);
	}

	// ---------------------------------------------------------------- progress updates

	const clip = (t: string, n: number) => (t.length > n ? `${t.slice(0, n)}…` : t);

	function describeArgs(args: any): string {
		if (args == null) return "";
		if (typeof args !== "object") return clip(String(args), 200);
		const parts = Object.entries(args)
			.filter(([k]) => !/^(content|new_?string|old_?string|edits?|patch)$/i.test(k)) // skip file bodies
			.map(([k, v]) => `${k}=${typeof v === "string" ? v : JSON.stringify(v)}`);
		return clip(parts.join(" "), 240);
	}

	function resultText(r: any): string {
		const c = r?.content;
		if (Array.isArray(c)) return c.filter((p: any) => p?.type === "text").map((p: any) => p.text).join(" ");
		return typeof r === "string" ? r : "";
	}

	async function asideFor(request: string, said: string[], batch: string[]): Promise<string> {
		const input = [
			`THEIR REQUEST:\n${clip(request || "(unknown)", 800)}`,
			`ALREADY SAID:\n${said.slice(-6).join("\n") || "(nothing yet)"}`,
			`ACTIVITY SINCE THE LAST UPDATE (oldest first):\n${clip(batch.join("\n"), 4000)}`,
		].join("\n\n");
		const out = await luna<{ say: string }>("aside", NARRATOR_PROMPT, input, NARRATOR_SCHEMA);
		return (out.say || "").trim();
	}

	async function maybeNarrate() {
		const ctx = hctx;
		if (!narrate || !enabled || !running || narrating || !activity.length || !ctx) return;
		if (isPlaying() || userTalking || held || rec || ask) return;
		const now = Date.now();
		if (now - runStartAt < 4000 || now - lastNarrateAt < CFG.narrateGap * 1000) return;
		narrating = true;
		const gen = runGen;
		const batch = activity;
		activity = [];
		try {
			const say = await asideFor(lastPrompt, narrated, batch);
			log("aside", { batch, say, dropped: gen !== runGen });
			if (gen !== runGen || !say || !running) return;
			narrated.push(say);
			lastNarrateAt = Date.now();
			ctx.ui.notify(`💭 ${say}`, "info");
			if (!isPlaying() && !userTalking && !held) void speak(say, "aside");
		} catch (e: any) {
			log("aside", { error: e.message });
		} finally {
			narrating = false;
		}
	}

	function startRun() {
		runGen++;
		running = true;
		runStartAt = Date.now();
		lastNarrateAt = 0;
		activity = [];
		narrated = [];
		if (narrateTimer) clearInterval(narrateTimer);
		narrateTimer = setInterval(() => void maybeNarrate(), 1000);
	}

	function endRun() {
		runGen++;
		running = false;
		activity = [];
		if (narrateTimer) clearInterval(narrateTimer);
		narrateTimer = null;
	}

	// ---------------------------------------------------------------- the mouth

	async function speakReply(full: string, ctx: any) {
		let out: Mouth;
		const plain = full.length < 240 && !/[`\n#*\[]|https?:|\/\w/.test(full);
		try {
			if (plain) throw new Error("already speakable");
			const said = narrated.length ? `ALREADY SAID WHILE WORKING:\n${narrated.join("\n")}\n\n` : "";
			out = await luna<Mouth>("mouth", MOUTH_PROMPT, `${said}REPLY:\n${full}`, MOUTH_SCHEMA);
			if (!out.spoken?.trim()) throw new Error("empty");
		} catch {
			out = { spoken: prestrip(full), links: regexLinks(full), question: "", options: [] };
		}
		log("mouth", { full, out });
		lastSpoken = out.spoken.trim();
		pending = { question: out.question, options: out.options };
		const fresh = out.links.filter((l) => l.target).sort((a, b) => Number(!!b.offered) - Number(!!a.offered));
		const seen = new Set(fresh.map((l) => l.target));
		offers = [...fresh, ...offers.filter((l) => !seen.has(l.target)).map((l) => ({ ...l, offered: false }))].slice(0, 12);
		ctx.ui.notify(`🔊 ${lastSpoken}`, "info");
		if (fresh.length) ctx.ui.notify(`links: ${fresh.map((l, i) => `[${i + 1}] ${l.label}`).join(" · ")}`, "info");
		void speak(lastSpoken);
	}

	// ---------------------------------------------------------------- hands-free

	function bumpIdle() {
		if (idleTimer) clearTimeout(idleTimer);
		idleTimer = null;
		if (micOn && CFG.idleMinutes > 0)
			idleTimer = setTimeout(
				() => stopListening(hctx, `voice: no speech for ${CFG.idleMinutes} min, mic off · ${CFG.key} to listen`),
				CFG.idleMinutes * 60_000,
			);
	}

	async function resolveMic(): Promise<string> {
		if (micDevice !== null) return micDevice;
		const want = CFG.mic === "airpods" || CFG.mic === "bluetooth" ? "bluetooth" : CFG.mic;
		if (want === "default" || process.platform !== "darwin") return (micDevice = want === "builtin" || want === "bluetooth" ? "" : want);
		if (want !== "builtin" && want !== "bluetooth") return (micDevice = want);
		// builtin: the laptop mic (AirPods stay in high-quality playback mode).
		// bluetooth: AirPods' own mic (closer, but playback drops to call quality while it's open).
		try {
			const out = await new Promise<string>((res, rej) =>
				execFile("system_profiler", ["-json", "SPAudioDataType"], { timeout: 10_000 }, (e, so) => (e ? rej(e) : res(so))),
			);
			const items = JSON.parse(out).SPAudioDataType?.[0]?._items ?? [];
			const b = items.find((d: any) => d.coreaudio_device_input && d.coreaudio_device_transport === `coreaudio_device_type_${want}`);
			micDevice = b?._name ?? "";
		} catch {
			micDevice = "";
		}
		return micDevice;
	}

	function sendAudio(chunk: Buffer) {
		rt.send(JSON.stringify({ type: "input_audio_buffer.append", audio: chunk.toString("base64") }));
	}

	/** Raw 24 kHz mono PCM16 from whichever mic, in any chunk size. */
	function feed(chunk: Buffer) {
		if (!micOn) return;
		if (CFG.turns === "local") {
			pcmBuf = Buffer.concat([pcmBuf, chunk]);
			while (pcmBuf.length >= 4800) {
				vadFrame(pcmBuf.subarray(0, 4800));
				pcmBuf = pcmBuf.subarray(4800);
			}
			return;
		}
		if (!rt || !rtReady || rt.readyState !== 1) {
			preBuf.push(chunk);
			while (preBuf.reduce((n, b) => n + b.length, 0) > 96_000) preBuf.shift(); // keep ~2 s
			return;
		}
		pcmBuf = Buffer.concat([pcmBuf, chunk]);
		while (pcmBuf.length >= 4800) {
			sendAudio(pcmBuf.subarray(0, 4800)); // 100 ms
			pcmBuf = pcmBuf.subarray(4800);
		}
	}

	// Local turn detection: track the noise floor, call it speech when the level is well
	// above it, end the turn after a short quiet spell, then transcribe the clip.
	let vadFloor = 0.003;
	let vadSpeaking = false;
	let vadFrames: Buffer[] = []; // current utterance (with a little pre-roll)
	let vadRecent: { b: Buffer; loud: boolean }[] = [];
	let vadQuiet = 0; // consecutive quiet frames
	let vadVoiced = 0; // loud frames in this utterance
	let vadPeak = 0;

	function vadReset() {
		vadSpeaking = false;
		vadFrames = [];
		vadRecent = [];
		vadQuiet = vadVoiced = 0;
		vadPeak = 0;
	}

	function vadFrame(frame: Buffer) {
		let sum = 0;
		for (let i = 0; i + 1 < frame.length; i += 2) {
			const v = frame.readInt16LE(i) / 32768;
			sum += v * v;
		}
		const rms = Math.sqrt(sum / (frame.length / 2));
		const threshold = Math.max(CFG.vadLevel, vadFloor * 3.5);
		const loud = rms > threshold;
		if (!vadSpeaking) {
			if (!loud) vadFloor = Math.max(0.0005, vadFloor * 0.97 + rms * 0.03); // adapt to the room
			vadRecent.push({ b: frame, loud });
			if (vadRecent.length > 4) vadRecent.shift();
			if (vadRecent.slice(-3).filter((f) => f.loud).length >= 2) {
				vadSpeaking = true;
				vadFrames = vadRecent.map((f) => f.b); // keep the onset
				vadVoiced = 2;
				vadQuiet = 0;
				vadPeak = rms;
				onSpeechStart();
			}
			return;
		}
		vadFrames.push(frame);
		vadPeak = Math.max(vadPeak, rms);
		if (rms > threshold * 0.7) {
			vadQuiet = 0;
			if (loud) vadVoiced++;
		} else vadQuiet++;
		const ended = vadQuiet * 0.1 >= CFG.endSilence;
		if (!ended && vadFrames.length < 600) return; // also cap a turn at 60 s
		const frames = vadFrames;
		const voiced = vadVoiced;
		const stats = { secs: frames.length / 10, voiced: voiced / 10, peak: +vadPeak.toFixed(3), floor: +vadFloor.toFixed(4) };
		vadReset();
		if (voiced < 3) {
			// a click or a bump, not speech
			log("vad", { ...stats, skipped: true });
			userTalking = false;
			releaseSpeech(true);
			status(hctx);
			return;
		}
		log("vad", stats);
		const pcm = Buffer.concat(frames.slice(0, frames.length - Math.max(0, vadQuiet - 3)));
		void transcribeTurn(pcm);
	}

	function pcmToWav(pcm: Buffer, rate = 24000): Buffer {
		const h = Buffer.alloc(44);
		h.write("RIFF", 0);
		h.writeUInt32LE(36 + pcm.length, 4);
		h.write("WAVEfmt ", 8);
		h.writeUInt32LE(16, 16);
		h.writeUInt16LE(1, 20);
		h.writeUInt16LE(1, 22);
		h.writeUInt32LE(rate, 24);
		h.writeUInt32LE(rate * 2, 28);
		h.writeUInt16LE(2, 32);
		h.writeUInt16LE(16, 34);
		h.write("data", 36);
		h.writeUInt32LE(pcm.length, 40);
		return Buffer.concat([h, pcm]);
	}

	let turnSeq = 0;
	async function transcribeTurn(pcm: Buffer) {
		const seq = ++turnSeq;
		const echoCheck = wasPlayingAtStart;
		status(hctx, "… transcribing");
		const file = join(workdir, `turn-${seq}.wav`);
		writeFileSync(file, pcmToWav(pcm));
		try {
			const { text, languages } = await transcribe(file);
			onHeard(text, languages, echoCheck);
		} catch (e: any) {
			userTalking = false;
			releaseSpeech(true);
			status(hctx);
			hctx?.ui.notify(`voice: ${e.message}`, "error");
		}
	}

	function onSpeechStart() {
		userTalking = true;
		bumpIdle();
		if (fragmentTimer) clearTimeout(fragmentTimer);
		fragmentTimer = null;
		wasPlayingAtStart = isPlaying();
		holdSpeech();
		status(hctx, "● hearing you");
	}

	/** A finished hands-free turn, from either turn detector. */
	function onHeard(text: string, langs: string[], echoCheck: boolean) {
		userTalking = vadSpeaking; // local mode: they may already be talking again
		if (!userTalking) status(hctx);
		log("stt", { raw: text, languages: langs, handsFree: true });
		chain = chain
			.then(async () => {
				if (!micOn || !hctx) return;
				if (!text) {
					releaseSpeech(true);
					if (fragment) await handleUtterance("", hctx); // nothing more came: send what we have
					return;
				}
				if (echoCheck && isEcho(text)) {
					log("stt", { dropped: text, why: "echo of Pi's own voice" });
					return releaseSpeech(true);
				}
				await handleUtterance(text, hctx, langs, { stitch: true });
			})
			.catch((err) => hctx?.ui.notify(`voice: ${err.message}`, "error"));
	}

	async function startMic() {
		if (CFG.testPcm) {
			const data = readFileSync(CFG.testPcm);
			let off = 0;
			const iv = setInterval(() => {
				if (CFG.turns === "server" && !rtReady) return; // start the clip once the session is listening
				feed(off < data.length ? data.subarray(off, off + 4800) : Buffer.alloc(4800));
				off += 4800;
			}, 100);
			mic = { kill: () => clearInterval(iv) };
			return;
		}
		if (CFG.audio) {
			const ac = new AbortController();
			micAbort = ac;
			mic = { kill: () => ac.abort() };
			try {
				const res = await fetch(`${CFG.audio}/mic`, { method: "POST", headers: { Authorization: `Bearer ${CFG.token}` }, signal: ac.signal });
				if (!res.ok || !res.body) throw new Error(`HTTP ${res.status} ${(await res.text()).slice(0, 120)}`);
				for await (const c of res.body as any) feed(Buffer.from(c));
				if (micOn && micAbort === ac) stopListening(hctx, "voice: the audio helper closed the mic");
			} catch (e: any) {
				if (!ac.signal.aborted && micOn) stopListening(hctx, `voice: remote mic failed (${e.message})`);
			}
			return;
		}
		const dev = await resolveMic();
		if (!micOn) return;
		const input = dev ? ["-t", process.platform === "darwin" ? "coreaudio" : "alsa", dev] : ["-d"];
		const p = spawn("sox", ["-q", ...input, "-t", "raw", "-r", "24000", "-c", "1", "-b", "16", "-e", "signed-integer", "-"], {
			stdio: ["ignore", "pipe", "pipe"],
		});
		let err = "";
		p.stderr!.on("data", (d) => (err += d));
		p.stdout!.on("data", feed);
		p.on("error", (e) => hctx?.ui.notify(`voice: can't open the mic (${e.message}); is sox installed?`, "error"));
		p.on("exit", (code) => {
			if (mic !== handle) return;
			mic = null;
			if (!micOn) return;
			if (dev && /can ?not open/i.test(err)) {
				micDevice = "";
				hctx?.ui.notify(`voice: mic "${dev}" isn't available, using the default input`, "warning");
				void startMic();
				return;
			}
			stopListening(hctx, `voice: mic stopped (${err.trim().split("\n").pop() || `exit ${code}`})`);
		});
		const handle = { kill: () => p.kill() };
		mic = handle;
	}

	function connectRT() {
		const ws = new (globalThis as any).WebSocket("wss://api.openai.com/v1/realtime?intent=transcription", {
			headers: { Authorization: `Bearer ${apiKey()}` },
		});
		rt = ws;
		rtReady = false;
		ws.onopen = () =>
			ws.send(
				JSON.stringify({
					type: "session.update",
					session: {
						type: "transcription",
						audio: {
							input: {
								format: { type: "audio/pcm", rate: 24000 },
								transcription: {
									model: CFG.rtModel,
									...(CFG.lang ? { languages: [CFG.lang] } : {}),
									...(vocabulary(40).length ? { prompt: `Vocabulary: ${vocabulary(40).join(", ")}.` } : {}),
								},
								turn_detection: { type: "semantic_vad", eagerness: CFG.eagerness },
								noise_reduction: { type: CFG.audio || CFG.mic === "builtin" ? "far_field" : "near_field" },
							},
						},
					},
				}),
			);
		ws.onmessage = (m: any) => {
			if (rt !== ws) return;
			try {
				onRT(JSON.parse(String(m.data)));
			} catch (e: any) {
				log("rt", { error: e.message });
			}
		};
		ws.onerror = () => {}; // onclose follows
		ws.onclose = (e: any) => {
			if (rt !== ws) return;
			rt = null;
			rtReady = false;
			log("rt", { closed: e.code, reason: e.reason });
			if (!micOn) return;
			if (++reconnects > 5) return stopListening(hctx, `voice: lost the transcription connection (${e.code} ${e.reason || ""})`);
			setTimeout(() => micOn && !rt && connectRT(), 1000 * reconnects);
		};
	}

	function onRT(e: any) {
		if (!String(e.type).endsWith(".delta")) log("rt", { event: e.type });
		switch (e.type) {
			case "session.updated": {
				rtReady = true;
				reconnects = 0;
				const early = preBuf;
				preBuf = [];
				for (const b of early) feed(b);
				status(hctx);
				break;
			}
			case "input_audio_buffer.speech_started":
				onSpeechStart();
				break;
			case "input_audio_buffer.speech_stopped":
				status(hctx, "… transcribing");
				break;
			case "conversation.item.input_audio_transcription.completed":
				onHeard(String(e.transcript ?? "").trim(), (e.languages ?? []).map((l: any) => l.code), wasPlayingAtStart);
				break;
			case "conversation.item.input_audio_transcription.failed":
				userTalking = false;
				releaseSpeech(true);
				status(hctx);
				log("rt", { failed: e.error });
				break;
			case "error":
				log("rt", { error: e.error });
				hctx?.ui.notify(`voice: transcription error (${e.error?.message ?? "unknown"})`, "warning");
				break;
		}
	}

	async function startListening(ctx: any) {
		hctx = ctx;
		if (micOn) return;
		micOn = true;
		reconnects = 0;
		preBuf = [];
		pcmBuf = Buffer.alloc(0);
		status(ctx, "… starting mic");
		vadReset();
		if (CFG.turns === "server") connectRT();
		else status(ctx);
		bumpIdle();
		void startMic();
	}

	function stopListening(ctx: any, why?: string) {
		micOn = false;
		vadReset();
		rtReady = false;
		userTalking = false;
		if (idleTimer) clearTimeout(idleTimer);
		idleTimer = null;
		const m = mic;
		mic = null;
		micAbort = null;
		m?.kill();
		const w = rt;
		rt = null;
		try {
			w?.close();
		} catch {}
		releaseSpeech(true);
		if (why) ctx?.ui.notify(why, "info");
		status(ctx);
	}

	function setHandsFree(on: boolean, ctx: any) {
		handsFree = on;
		if (on) {
			enabled = true;
			if (rec) rec = (rec !== "remote" && rec.kill(), null);
			void startListening(ctx);
		} else stopListening(ctx);
		status(ctx);
	}

	// ---------------------------------------------------------------- events

	if (env.PI_VOICE_SELFTEST) (globalThis as any).__piVoice = { vocabulary, hear, learnMessage, asideFor };

	pi.on("session_start", async (_e, ctx) => {
		hctx = ctx;
		enabled = enabled || !!pi.getFlag("voice");
		if (pi.getFlag("listen") && !handsFree) setHandsFree(true, ctx);
		status(ctx);
		// learn the project's vocabulary from the session so far (agent side only: earlier
		// spoken prompts may hold the very mis-hearings we're trying to fix)
		try {
			vocab.clear();
			for (const e of ctx.sessionManager.getBranch().slice(-400)) if ((e as any).type === "message") learnMessage((e as any).message, false);
		} catch {}
	});

	pi.on("input", async (event) => {
		if (event.source !== "interactive") return { action: "continue" };
		stopSpeaking(); // typing silences speech
		if (ask) {
			// a typed answer to a pending ask_user question
			const text = event.text.trim();
			const n = /^\d+$/.test(text) ? parseInt(text, 10) : 0;
			const opt = ask.options[n - 1];
			ask.answer(opt ? `User chose option ${n}: ${opt.text}` : `User answered: ${text}`);
			return { action: "handled" };
		}
		return { action: "continue" };
	});

	pi.on("agent_start", async (_e, ctx) => {
		hctx = ctx;
		runText = "";
		startRun();
	});

	pi.on("message_start", async (event) => {
		if (event.message?.role === "user") {
			lastPrompt = textOf(event.message).trim() || lastPrompt;
			learnMessage(event.message, true);
		}
	});

	pi.on("message_end", async (event) => {
		if (event.message?.role !== "assistant") return;
		const t = textOf(event.message).trim();
		if (t) runText = t;
		learnMessage(event.message, false);
		const c = (event.message as any).content;
		if (Array.isArray(c))
			for (const part of c)
				if (part?.type === "thinking" && part.thinking?.trim()) activity.push(`thinking: ${clip(part.thinking.trim(), 700)}`);
		if (t) activity.push(`note: ${clip(t, 600)}`);
	});

	pi.on("tool_execution_start", async (event) => {
		activity.push(`tool ${event.toolName} started: ${describeArgs(event.args)}`);
		learnPaths(event.args);
	});

	pi.on("tool_execution_end", async (event) => {
		const secs = event.durationMs ? ` after ${Math.round(event.durationMs / 1000)}s` : "";
		const r = clip(resultText(event.result).replace(/\s+/g, " ").trim(), event.isError ? 300 : 160);
		activity.push(`tool ${event.toolName} ${event.isError ? "FAILED" : "finished"}${secs}${r ? `: ${r}` : ""}`);
	});

	pi.on("agent_settled", async (event, ctx) => {
		hctx = ctx;
		endRun();
		if (event.aborted || !runText) return;
		lastFull = runText;
		if (enabled) void speakReply(runText, ctx); // don't block the settle handler
	});

	pi.on("session_shutdown", async () => {
		endRun();
		stopListening(null);
		stopSpeaking();
		if (rec && rec !== "remote") rec.kill();
	});

	// ---------------------------------------------------------------- controls

	pi.registerShortcut(CFG.key, {
		description: "Voice: start / stop-and-send (hands-free: mic on / off)",
		handler: async (ctx) => {
			if (handsFree) {
				hctx = ctx;
				if (micOn) stopListening(ctx);
				else void startListening(ctx);
				return;
			}
			if (busy) return;
			if (!rec) return void (await startRecording(ctx));
			busy = true;
			try {
				const file = await stopRecording();
				const st = wavStats(file);
				if (st && (st.secs < 0.4 || st.peak < 0.01)) {
					log("stt", { skipped: st });
					ctx.ui.notify(st.secs < 0.4 ? "voice: too short, ignored" : "voice: silence, ignored", "info");
					return;
				}
				status(ctx, "… transcribing");
				const { text: raw, languages } = await transcribe(file);
				log("stt", { raw, languages, askPending: !!ask });
				status(ctx);
				if (!raw) ctx.ui.notify("voice: heard nothing", "info");
				else await handleUtterance(raw, ctx, languages);
			} catch (e: any) {
				ctx.ui.notify(`voice: ${e.message}`, "error");
			} finally {
				busy = false;
				status(ctx);
			}
		},
	});

	pi.registerCommand("voice", {
		description: "Spoken replies: /voice [on|off] · hands-free: /voice listen · progress updates: /voice narrate · sounds: /voice chimes",
		handler: async (args, ctx) => {
			hctx = ctx;
			const [a0, a1] = (args ?? "").trim().split(/\s+/);
			if (a0 === "listen") {
				const on = a1 === "on" ? true : a1 === "off" ? false : !handsFree;
				setHandsFree(on, ctx);
				ctx.ui.notify(on ? `hands-free on: just talk · ${CFG.key} turns the mic off and on` : "hands-free off: back to push-to-talk", "info");
				return;
			}
			if (a0 === "narrate" || a0 === "chimes") {
				const cur = a0 === "narrate" ? narrate : chimes;
				const on = a1 === "on" ? true : a1 === "off" ? false : !cur;
				if (a0 === "narrate") narrate = on;
				else chimes = on;
				ctx.ui.notify(`voice ${a0 === "narrate" ? "progress updates" : "chimes"} ${on ? "on" : "off"}`, "info");
				return;
			}
			enabled = a0 === "on" ? true : a0 === "off" ? false : !enabled;
			if (!enabled) stopSpeaking();
			status(ctx);
			ctx.ui.notify(`voice replies ${enabled ? "on" : "off"}`, "info");
		},
	});

	pi.registerCommand("say-again", {
		description: "Repeat the last spoken reply",
		handler: async () => void speak(lastSpoken),
	});

	pi.registerCommand("links", {
		description: "Show links and files on offer (open with /links N)",
		handler: async (args, ctx) => {
			const n = parseInt(args ?? "", 10);
			if (n >= 1 && n <= offers.length) return openTarget(offers[n - 1].target, ctx.cwd, ctx);
			ctx.ui.notify(offers.length ? describeOffers() : "no links on offer", "info");
		},
	});

	// ---------------------------------------------------------------- ask_user tool

	pi.registerTool({
		name: "ask_user",
		label: "Ask user",
		description:
			"Ask the user a question with a short list of options and wait for their answer. " +
			"Use whenever you need the user to choose between approaches or confirm before proceeding, " +
			"instead of ending your turn with the question in prose. The user may be listening rather " +
			"than reading, so keep the question and option labels short and speakable.",
		parameters: Type.Object({
			question: Type.String({ description: "The question, one short sentence" }),
			options: Type.Array(
				Type.Object({
					label: Type.String({ description: "Short speakable label, a few words" }),
					detail: Type.Optional(Type.String({ description: "Optional longer description shown on screen" })),
				}),
				{ description: "2-6 options" },
			),
		}),
		executionMode: "sequential",
		async execute(_id, params: any, signal, _onUpdate, ctx: any) {
			const options: Option[] = params.options.map((o: any) => ({
				label: o.label,
				text: o.detail ? `${o.label}: ${o.detail}` : o.label,
			}));
			if (!ctx.hasUI) {
				return { content: [{ type: "text", text: "No interactive user available; decide yourself and say what you chose." }], details: {} };
			}

			{
				const spoken = options.map((o, i) => `Option ${NUM[i] ?? i + 1}, ${prestrip(o.label)}.`).join(" ");
				const line = `${prestrip(params.question)} ${spoken} Which would you like?`;
				if (enabled) void speak(line);
			}

			// No modal dialog: it would take keyboard focus and block the voice shortcut.
			// Show the options above the editor; answer by voice, a number, or free text.
			const answer = await new Promise<string>((res) => {
				const finish = (s: string) => {
					ask = null;
					ctx.ui.setWidget("voice-ask", undefined);
					res(s);
				};
				ask = { question: params.question, options, answer: finish };
				signal?.addEventListener("abort", () => finish("User dismissed the question without answering."));
				ctx.ui.setWidget("voice-ask", [
					`❓ ${params.question}`,
					...options.map((o, i) => `   ${i + 1}. ${o.text}`),
					`   answer: ${CFG.key} to speak, or type a number or your own answer`,
				]);
			});
			log("ask", { answer });
			return { content: [{ type: "text", text: answer }], details: { question: params.question, answer } };
		},
	});
}
