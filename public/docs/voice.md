# Talking to AI4 out loud

You can talk to the AI4 chat of a box while you're away from the keyboard. What you say goes
into the chat as a message. You'll hear brief updates in a quieter voice as AI4 works, then
its reply. When AI4 asks you to choose, the choices are read out and you answer by saying
one. The microphone and speakers can be this computer's, or those of the computer you sit at when
Field runs on another machine.

Voice sends your speech to OpenAI for transcription and uses OpenAI to clean up the text and
speak the replies, with the key from the AI panel on `/welcome`. If all you want is to dictate a
prompt, [push-to-talk](voice_input.md) transcribes it on your own machine with Whisper.

## What it needs

- **sox**, which records the microphone (and plays sound on Linux and Windows).
- **Node 23.5 or newer**, which runs the voice bridge.
- **Python 3**, which runs the small helper that owns the microphone and speakers.
- **An OpenAI API key**, entered in the AI panel on `/welcome`.

`./field.sh --setup` offers them as "Talking to AI4 out loud (voice)". By hand:

| Platform | Command |
| --- | --- |
| macOS | `brew install sox node` |
| Ubuntu, Debian | `sudo apt install sox libsox-fmt-mp3`, and Node from your distribution if it is new enough, else from nodejs.org or nvm |
| Windows | `winget install --id ChrisBagwell.SoX --exact` and `winget install --id OpenJS.NodeJS.LTS --exact` |

## Start talking

Open `/welcome#voice`. The panel checks each requirement and says what is missing. Then:

1. Choose where the microphone is: **This machine**, or **Another computer** (below).
2. Press **Test speakers** for a chime, and **Test microphone** while you say something.
3. Pick the document under **Talk to** and press **Start voice**.

Voice follows the AI4 chat you last typed into or opened. To pin one, put the box's name in
**chat**. With **hands-free** on it listens all the time and decides for itself when you have
finished speaking. Talk over a reply to pause it; say "stop" to silence it; "stop listening" turns
the microphone off.

While AI4 works, short progress updates are spoken in a second, quieter voice, at most one every
ten seconds. The final reply leaves out what they already said. Paths, code and links are never
read out; when a reply has something worth opening, voice offers to open it.

## A microphone on another computer

When Field runs on another machine (over Tailscale, say), run the helper on the computer you sit
at. It needs Python 3 and sox, and nothing else from Field:

```diffstatic {data-lang=bash}
python3 optional/voice/voice_helper.py --mic airpods
```

It prints its address and a token. Choose **Another computer** in the panel, paste both, and save.
On macOS `--mic builtin` (the default) uses the laptop's own microphone so AirPods stay in
high-quality playback, and `--mic airpods` uses the AirPods' microphone at the cost of call-quality
playback.

## Voices

Replies and progress updates each have a voice, chosen from OpenAI's: marin and cedar are the
newest and the defaults. **speed** plays everything faster without raising the pitch.

## Names in your project

You shouldn't have to spell out the names of your libraries and variables as you talk. Voice
uses names from the chat and the box's code to correct the transcript: "Staxl hooks" becomes
"StackSL hooks".

## Running it from a terminal

The panel runs `optional/voice/field-voice.ts`. You can run it yourself instead, which gives
keyboard controls (space talks, `l` toggles hands-free, `b` switches chat):

```diffstatic {data-lang=bash}
node optional/voice/field-voice.ts --listen --document myDocument
```

Its settings are the `PI_VOICE_*` environment variables listed in
[optional/voice/README.md](https://github.com/OpenEndedGroup/Field4/blob/main/optional/voice/README.md).
The same front end also works with the Pi coding agent.
