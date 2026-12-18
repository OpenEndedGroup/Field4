#!/usr/bin/env python3
"""
voice_helper: the microphone, speakers and browser half of Field voice (and pi voice).

Runs on the machine you sit at. The voice bridge (field-voice.ts, or voice.ts inside Pi) runs where
Field or Pi runs, which can be another machine on your Tailscale network, and talks to this helper
over HTTP. Python stdlib only, plus sox for recording and (off macOS) playback.

  python3 voice_helper.py                  # binds to this machine's Tailscale IPv4
  python3 voice_helper.py --host 127.0.0.1 # Field on this same machine
  python3 voice_helper.py --mic airpods    # macOS hands-free input: builtin (default), airpods, default, or a device name
  python3 voice_helper.py --editor cursor  # also lets the bridge open files in Cursor over SSH

On the machine running the bridge:
  export PI_VOICE_AUDIO=http://<this-machine-tailscale-name-or-ip>:7788
  export PI_VOICE_TOKEN=<token printed below>

Platforms: macOS plays with afplay and records through CoreAudio; Linux and Windows play and record
with sox (`play`/`sox -d`). Install sox with `brew install sox`, `sudo apt install sox`, or
`winget install --id ChrisBagwell.SoX`.

Endpoints (all need "Authorization: Bearer <token>"; POST unless noted):
  GET /health  {"ok", "platform", "formats": audio formats /play accepts, "mic": resolved input}
  GET /devices {"inputs": [names]} microphones this helper can see
  /rec/start   start recording (push-to-talk)
  /rec/stop    stop; responds with the WAV
  /play        body = audio bytes (mp3/wav); plays, replacing anything playing (?volume=0..1&speed=0.5..3)
  /chime       body = short WAV; plays alongside whatever is playing
  /say         body = text; speaks with the system voice (?speed=&voice=)
  /stop        stop playback
  /pause       pause playback (the user started talking over it)
  /resume      resume paused playback
  /mic         hands-free: streams raw 24 kHz mono PCM16 from the mic until the client hangs up
  /open        JSON {"url": "https://..."}  or  {"host": "box", "path": "/abs/file", "line": 12}
"""
import argparse
import hmac
import json
import os
import platform
import re
import secrets
import shutil
import signal
import subprocess
import sys
import tempfile
import threading
import time
import wave
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

TOKEN_FILE = Path.home() / ".config" / "pi-voice" / "token"
SYSTEM = {"Darwin": "macos", "Windows": "windows"}.get(platform.system(), "linux")
TAILSCALE_CANDIDATES = [
    "tailscale",
    "/Applications/Tailscale.app/Contents/MacOS/Tailscale",
    r"C:\Program Files\Tailscale\tailscale.exe",
]
HOST_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._@-]*$")
PCM = ["-t", "raw", "-r", "24000", "-c", "1", "-b", "16", "-e", "signed-integer"]


def tailscale_ip():
    for exe in TAILSCALE_CANDIDATES:
        if shutil.which(exe) or os.path.exists(exe):
            try:
                out = subprocess.run([exe, "ip", "-4"], capture_output=True, text=True, timeout=5)
                ip = out.stdout.strip().splitlines()[0] if out.returncode == 0 and out.stdout.strip() else ""
                if ip:
                    return ip
            except Exception:  # noqa: BLE001
                pass
    return None


def load_token():
    if os.environ.get("PI_VOICE_TOKEN"):
        return os.environ["PI_VOICE_TOKEN"]
    if TOKEN_FILE.exists():
        return TOKEN_FILE.read_text().strip()
    TOKEN_FILE.parent.mkdir(parents=True, exist_ok=True)
    tok = secrets.token_urlsafe(24)
    TOKEN_FILE.write_text(tok)
    if SYSTEM != "windows":
        TOKEN_FILE.chmod(0o600)
    return tok


def sox_exe():
    return shutil.which("sox") or shutil.which("sox.exe")


def sox_formats():
    """The file types this sox can read; Linux builds read mp3 only with libsox-fmt-mp3."""
    exe = sox_exe()
    if not exe:
        return set()
    try:
        out = subprocess.run([exe, "-h"], capture_output=True, text=True, timeout=5).stdout
        m = re.search(r"AUDIO FILE FORMATS:(.*)", out)
        return set(m.group(1).split()) if m else set()
    except Exception:  # noqa: BLE001
        return set()


def macos_inputs():
    """[(name, transport)] for every CoreAudio input."""
    try:
        out = subprocess.run(["system_profiler", "-json", "SPAudioDataType"], capture_output=True, text=True, timeout=10)
        items = json.loads(out.stdout)["SPAudioDataType"][0]["_items"]
        return [(d["_name"], d.get("coreaudio_device_transport", "")) for d in items if d.get("coreaudio_device_input")]
    except Exception:  # noqa: BLE001
        return []


def linux_inputs():
    if shutil.which("pactl"):
        try:
            out = subprocess.run(["pactl", "list", "short", "sources"], capture_output=True, text=True, timeout=5).stdout
            return [line.split("\t")[1] for line in out.splitlines() if "\t" in line and ".monitor" not in line]
        except Exception:  # noqa: BLE001
            pass
    return []


def input_args(dev):
    """sox arguments that read from [dev], "" meaning the system's default input."""
    if not dev:
        return ["-d"]
    if SYSTEM == "macos":
        return ["-t", "coreaudio", dev]
    if SYSTEM == "windows":
        return ["-t", "waveaudio", dev]
    return ["-t", "pulseaudio", dev] if shutil.which("pactl") else ["-t", "alsa", dev]


def wav_seconds(path):
    try:
        with wave.open(str(path)) as w:
            return w.getnframes() / float(w.getframerate())
    except Exception:  # noqa: BLE001
        return 0.0


class Player:
    """Plays a file at a volume and speed (pitch kept), and can pause and resume it."""

    def __init__(self, path, volume, speed, mute, cmd=None, env=None):
        self.path, self.volume, self.speed, self.mute = path, volume, speed, mute
        self.fixed, self.env = cmd, env  # a fixed command (the system voice) can't resume mid-way
        self.proc = None
        self.paused = False
        self.started = 0.0
        self.offset = 0.0  # seconds of the file already played before the current process (Windows resume)
        if not mute:
            self._start()

    def _cmd(self):
        if self.fixed:
            return self.fixed
        if SYSTEM == "macos":
            rate = ["-r", f"{self.speed:.2f}", "-q", "1"] if self.speed != 1 else []
            return ["afplay", "-v", f"{self.volume:.2f}", *rate, str(self.path)]
        effects = ["vol", f"{self.volume:.2f}"]
        if self.speed != 1:
            effects += ["tempo", "-s", f"{self.speed:.2f}"]
        if self.offset > 0:
            effects = ["trim", f"{self.offset:.2f}", *effects]
        return [sox_exe() or "sox", "-q", str(self.path), "-d", *effects]

    def _start(self):
        self.proc = subprocess.Popen(self._cmd(), env=self.env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        self.started = time.monotonic()

    def alive(self):
        return self.proc is not None and (self.paused or self.proc.poll() is None)

    def pause(self, on):
        if not self.proc or self.paused == on or (not self.paused and self.proc.poll() is not None):
            return
        if SYSTEM != "windows":
            self.proc.send_signal(signal.SIGSTOP if on else signal.SIGCONT)
        elif on:
            # no SIGSTOP on Windows: stop, remember how far it got, and start again from there
            self.offset += (time.monotonic() - self.started) * self.speed
            self.proc.terminate()
        else:
            self._start()
        self.paused = on

    def kill(self):
        if self.proc and self.proc.poll() is None:
            self.proc.terminate()
            if self.paused and SYSTEM != "windows":
                self.proc.send_signal(signal.SIGCONT)  # a stopped process acts on SIGTERM once continued
        self.proc = None
        self.paused = False


class Audio:
    def __init__(self, test_wav=None, mute=False, editor=None, dry_run=False, mic="builtin", test_pcm=None):
        self.lock = threading.Lock()
        self.tmp = Path(tempfile.mkdtemp(prefix="pi-voice-helper-"))
        self.rec = None
        self.player = None
        self.test_wav, self.mute, self.editor, self.dry_run = test_wav, mute, editor, dry_run
        self.mic, self.test_pcm = mic, test_pcm
        self.mic_proc = None
        self.mic_gen = 0
        self.mic_device = None
        self.formats = ["mp3", "wav"] if SYSTEM == "macos" else (["mp3", "wav"] if "mp3" in sox_formats() else ["wav"])

    # inputs
    def inputs(self):
        if SYSTEM == "macos":
            return [n for n, _ in macos_inputs()]
        if SYSTEM == "linux":
            return linux_inputs()
        return []

    def resolve_mic(self):
        if self.mic_device is not None:
            return self.mic_device
        if self.mic in ("default", ""):
            self.mic_device = ""
        elif self.mic not in ("builtin", "airpods", "bluetooth"):
            self.mic_device = self.mic
        else:
            # builtin: the laptop's own mic, so AirPods stay in high-quality playback mode.
            # airpods/bluetooth: the headset's mic; playback drops to call quality while it's open.
            # Only macOS says which input is which; elsewhere both mean the default input.
            want = "coreaudio_device_type_" + ("builtin" if self.mic == "builtin" else "bluetooth")
            self.mic_device = next((n for n, t in macos_inputs() if t == want), "") if SYSTEM == "macos" else ""
        return self.mic_device

    def stream_mic(self, out):
        """Write raw PCM to `out` until the client goes away or a newer stream starts."""
        with self.lock:
            self.mic_gen += 1
            gen = self.mic_gen
            if self.mic_proc and self.mic_proc.poll() is None:
                self.mic_proc.terminate()
            self.mic_proc = None
        try:
            if self.test_pcm:
                data = Path(self.test_pcm).read_bytes()
                off = 0
                while self.mic_gen == gen:
                    out.write(data[off:off + 4800] if off < len(data) else bytes(4800))
                    out.flush()
                    off += 4800
                    time.sleep(0.1)
                return
            dev = self.resolve_mic()
            cmd = [sox_exe() or "sox", "-q", *input_args(dev), *PCM, "-"]
            proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
            with self.lock:
                self.mic_proc = proc
            log(f"mic on ({dev or 'default input'})")
            got = 0
            while self.mic_gen == gen:
                chunk = proc.stdout.read1(4800) if hasattr(proc.stdout, "read1") else proc.stdout.read(4800)
                if not chunk:
                    break
                got += len(chunk)
                out.write(chunk)
                out.flush()
            if proc.poll() is not None and got == 0 and dev:
                err = proc.stderr.read().decode(errors="replace").strip()
                log(f"mic {dev!r} failed ({err.splitlines()[-1] if err else proc.returncode}); falling back to the default input")
                self.mic_device = ""
        except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
            pass
        finally:
            with self.lock:
                if self.mic_gen == gen and self.mic_proc:
                    if self.mic_proc.poll() is None:
                        self.mic_proc.terminate()
                    self.mic_proc = None
            log("mic off")

    # push-to-talk recording
    def rec_start(self):
        with self.lock:
            self._kill_player()
            if self.rec and self.rec.poll() is None:
                self.rec.terminate()
                self.rec.wait()
            wav = self.tmp / "utterance.wav"
            wav.unlink(missing_ok=True)
            if self.test_wav:
                self.rec = subprocess.Popen([sys.executable, "-c", "import time; time.sleep(3600)"])
            else:
                cmd = [sox_exe() or "sox", "-q", *input_args(self.resolve_mic()), "-c", "1", "-r", "16000", "-b", "16", str(wav)]
                self.rec = subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def rec_stop(self):
        with self.lock:
            if not self.rec:
                raise RuntimeError("not recording")
            if SYSTEM == "windows":
                self.rec.terminate()
            else:
                self.rec.send_signal(signal.SIGINT)  # sox finishes the WAV header on SIGINT
            try:
                self.rec.wait(timeout=3)
            except subprocess.TimeoutExpired:
                self.rec.kill()
            self.rec = None
            src = Path(self.test_wav) if self.test_wav else self.tmp / "utterance.wav"
            return src.read_bytes()

    # playback
    def _kill_player(self):
        if self.player:
            self.player.kill()
        self.player = None

    def pause(self, on):
        with self.lock:
            if self.player and self.player.alive():
                self.player.pause(on)
            log("pause" if on else "resume")

    def play(self, data, ctype, volume=1.0, speed=1.0):
        with self.lock:
            self._kill_player()
            ext = ".wav" if "wav" in ctype or data[:4] == b"RIFF" else ".mp3"
            if ext == ".mp3" and "mp3" not in self.formats:
                raise ValueError("this helper can't play mp3 (install libsox-fmt-mp3, or request wav)")
            f = self.tmp / f"speech{ext}"
            f.write_bytes(data)
            self.player = Player(f, volume, speed, self.mute)
            log(f"play {len(data)} bytes at volume {volume:.2f}, speed {speed:.2f}")

    def chime(self, data):
        f = self.tmp / f"chime-{len(data)}.wav"
        if not f.exists():
            f.write_bytes(data)
        if not self.mute:
            Player(f, 1.0, 1.0, False)  # alongside, never replacing, the current player
        log("chime")

    def say(self, text, speed=1.0, voice=None):
        with self.lock:
            self._kill_player()
            if not self.mute:
                cmd = say_command(text, speed, voice)
                if cmd:
                    self.player = Player(None, 1.0, speed, False, cmd=cmd, env=dict(os.environ, PI_VOICE_SAY=text))
            log(f"say {text[:60]!r}")

    def stop(self):
        with self.lock:
            self._kill_player()

    # opening things
    def open(self, req):
        url = req.get("url")
        if url:
            if not re.match(r"^https?://", url):
                raise ValueError("only http(s) URLs")
            cmd = {"macos": ["open", url], "linux": ["xdg-open", url]}.get(SYSTEM)
        else:
            host, path, line = req.get("host", ""), req.get("path", ""), req.get("line")
            if not self.editor:
                raise ValueError("file opening disabled (start the helper with --editor code|cursor)")
            if not HOST_RE.match(host) or not path.startswith("/"):
                raise ValueError("bad host or path")
            target = f"{path}:{int(line)}" if line else path
            cmd = [shutil.which(self.editor) or self.editor, "--remote", f"ssh-remote+{host}", "-g", target]
        log("open " + (" ".join(cmd) if cmd else url))
        if self.dry_run:
            return
        if cmd is None:
            os.startfile(url)  # Windows: the default browser  # noqa: S606
        else:
            subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def say_command(text, speed, voice):
    """The system's own text-to-speech, used only when the bridge's TTS fails. Text goes in the
    environment (PI_VOICE_SAY) on Windows, never into a command line."""
    if SYSTEM == "macos":
        rate = ["-r", str(round(180 * speed))] if speed != 1 else []
        return ["say", *(["-v", voice] if voice else []), *rate, text]
    if SYSTEM == "windows":
        script = ("Add-Type -AssemblyName System.Speech; $s = New-Object System.Speech.Synthesis.SpeechSynthesizer; "
                  f"$s.Rate = {max(-10, min(10, round((speed - 1) * 10)))}; $s.Speak($env:PI_VOICE_SAY)")
        return ["powershell", "-NoProfile", "-Command", script]
    for exe in ("espeak-ng", "espeak"):
        if shutil.which(exe):
            return [exe, "-s", str(round(175 * speed)), text]
    if shutil.which("spd-say"):
        return ["spd-say", "-w", text]
    return None


def log(msg):
    print(f"[voice_helper] {msg}", flush=True)


def speed_of(query):
    return min(3.0, max(0.5, float((query.get("speed") or ["1"])[0])))


def make_handler(audio, token):
    class H(BaseHTTPRequestHandler):
        def log_message(self, *a):
            pass

        def _authed(self):
            got = self.headers.get("Authorization", "")
            if hmac.compare_digest(got, f"Bearer {token}"):
                return True
            self._send(401, b"unauthorized")
            return False

        def _send(self, code, body=b"ok", ctype="text/plain"):
            self.send_response(code)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def _json(self, obj):
            self._send(200, json.dumps(obj).encode(), "application/json")

        def _body(self):
            n = int(self.headers.get("Content-Length") or 0)
            if n > 50_000_000:
                raise ValueError("too large")
            return self.rfile.read(n) if n else b""

        def do_GET(self):
            if not self._authed():
                return
            path = urlparse(self.path).path
            if path == "/health":
                return self._json({"ok": True, "platform": SYSTEM, "formats": audio.formats,
                                   "mic": audio.mic_device if audio.mic_device is not None else audio.mic,
                                   "sox": bool(sox_exe())})
            if path == "/devices":
                return self._json({"inputs": audio.inputs()})
            self._send(404, b"not found")

        def do_POST(self):
            if not self._authed():
                return
            try:
                body = self._body()
                url = urlparse(self.path)
                path, query = url.path, parse_qs(url.query)
                if path == "/rec/start":
                    audio.rec_start()
                    log("recording")
                    return self._send(200)
                if path == "/rec/stop":
                    wav = audio.rec_stop()
                    log(f"sent {len(wav)} bytes of audio")
                    return self._send(200, wav, "audio/wav")
                if path == "/play":
                    vol = min(1.0, max(0.0, float((query.get("volume") or ["1"])[0])))
                    audio.play(body, self.headers.get("Content-Type", "audio/mpeg"), vol, speed_of(query))
                    return self._send(200)
                if path == "/chime":
                    if len(body) > 2_000_000:
                        raise ValueError("chime too large")
                    audio.chime(body)
                    return self._send(200)
                if path == "/say":
                    audio.say(body.decode("utf8", "replace"), speed_of(query), (query.get("voice") or [None])[0])
                    return self._send(200)
                if path == "/stop":
                    audio.stop()
                    return self._send(200)
                if path in ("/pause", "/resume"):
                    audio.pause(path == "/pause")
                    return self._send(200)
                if path == "/mic":
                    self.send_response(200)
                    self.send_header("Content-Type", "application/octet-stream")
                    self.send_header("Connection", "close")
                    self.end_headers()
                    self.close_connection = True
                    audio.stream_mic(self.wfile)
                    return
                if path == "/open":
                    audio.open(json.loads(body or b"{}"))
                    return self._send(200)
                self._send(404, b"not found")
            except (ValueError, RuntimeError) as e:
                self._send(400, str(e).encode())
            except Exception as e:  # noqa: BLE001
                log(f"error on {self.path}: {e!r}")
                self._send(500, str(e).encode())

    return H


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--host", help="address to bind (default: this machine's Tailscale IPv4)")
    ap.add_argument("--port", type=int, default=7788)
    ap.add_argument("--editor", choices=["code", "cursor"],
                    help="allow opening remote files with this editor's --remote ssh-remote+HOST")
    ap.add_argument("--mic", default="builtin",
                    help="hands-free input: builtin (default; on macOS keeps AirPods in high-quality mode), "
                         "airpods (a Bluetooth headset's mic), default, or a device name")
    ap.add_argument("--test-wav", help=argparse.SUPPRESS)
    ap.add_argument("--test-pcm", help=argparse.SUPPRESS)
    ap.add_argument("--mute", action="store_true", help=argparse.SUPPRESS)
    ap.add_argument("--dry-run-open", action="store_true", help=argparse.SUPPRESS)
    args = ap.parse_args()

    host = args.host or tailscale_ip()
    if not host:
        sys.exit("couldn't find a Tailscale IP; is Tailscale running? (or pass --host)")
    if not args.test_wav and not args.test_pcm and not sox_exe():
        sys.exit("sox not found: brew install sox / sudo apt install sox / winget install --id ChrisBagwell.SoX")
    token = load_token()
    audio = Audio(args.test_wav, args.mute, args.editor, args.dry_run_open, args.mic, args.test_pcm)
    server = ThreadingHTTPServer((host, args.port), make_handler(audio, token))
    print(f"voice helper listening on http://{host}:{args.port} ({SYSTEM}; plays {', '.join(audio.formats)})")
    print("on the machine running Field or Pi:")
    print(f"  export PI_VOICE_AUDIO=http://{host}:{args.port}")
    print(f"  export PI_VOICE_TOKEN={token}")
    print("(the first recording may ask for microphone permission)", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
