"""Open the editable Arc Survey in a private Field using the installed experimental ICD."""
import argparse
import asyncio
import os
from pathlib import Path
import shlex
import sys
import tempfile

import field_backdoor as field


ROOT = Path(__file__).resolve().parents[1]
ARC = ROOT / 'optional/kosmickrisp-mesh/arc-survey'
BOXES = [
    ('renderer', '1   /   Launch renderer', None, 80, 75),
    ('samples', '2   /   Polyline samples', 'renderer', 80, 235),
    ('draw', '3   /   Fit and draw', 'samples', 80, 395),
    ('report', '4   /   Check GPU fits', 'draw', 80, 555),
    ('meter', '5   /   Measure scene rate', 'draw', 500, 555),
]


async def launch(args, workspace):
    logger = field.SessionLogger(field.LOG_ROOT, sys.argv[1:])
    client = field.FieldBackdoor(port=args.port, workspace=str(workspace),
                                 default_timeout=90, startup_timeout=600, logger=logger)

    async def command(*items):
        line = shlex.join(map(str, items))
        result = await field.dispatch_command(client, field.parse_command(line), line)
        if not result['ok']:
            raise RuntimeError(f"{line} failed: {str(result['data'])[:1600]}")
        return result

    try:
        await client.ensure_server()
        await client.connect()
        await client.open_document('ArcSurvey', scratch=False, timeout=90)
        for alias, name, parent, x, y in BOXES:
            if client.document_existed:
                # Re-open without overwriting the artist's edits.
                client.box_aliases[alias] = client.resolve_box_token(name)
                continue
            await command('new-box', '--name', name, '--alias', alias,
                          '--x', x, '--y', y, '--w', 360, '--h', 92)
            if parent:
                await command('connect', '@' + parent, '@' + alias)
            props = {'code': ARC / (alias + '.kt')}
            if alias == 'draw':
                props.update({stage: ARC / (stage + '.glsl') for stage in ('task', 'mesh', 'fragment')})
            for prop, path in props.items():
                await command('set', '@' + alias, prop, '--file', path)
        await command('launch', '@renderer', '--property', 'code')
        await command('wait-native-renderer', '@renderer', '--frames', 3, '--timeout', 20)
        await command('run', '@samples', '--property', 'code')
        await command('run', '@draw', '--property', 'code')
        print(f'Arc Survey  http://localhost:{client.port + 10000}/index.html?file=ArcSurvey', flush=True)
        if args.screenshot:
            await command('native-screenshot', args.screenshot.absolute(), '--uid', '@renderer',
                          '--wait-frames', 10, '--timeout', 20)
        if args.check:
            await command('launch', '@report', '--property', 'code')
            await command('wait-output', '@report', '--contains', 'Arc Survey GPU checks passed', '--timeout', 30)
            for alias in ('renderer', 'report'):
                for event in (await command('output', '@' + alias))['events']:
                    msg = event.get('payload', {}).get('html', '')
                    if msg and '<div' not in msg:
                        print(msg.strip())
            await command('stop', '@renderer')
        else:
            print('Select box 3 for the Fit controls. Type exit to close Field.', flush=True)
            await field.repl(client, json_mode=False)
    finally:
        await client.close()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--port', type=int, default=9488)
    parser.add_argument('--workspace', type=Path, default=Path.home() / '.afield/mesh-experiments')
    parser.add_argument('--check', action='store_true', help='Use a fresh document, check GPU fits and exit')
    parser.add_argument('--screenshot', type=Path)
    args = parser.parse_args()
    if os.getenv('VK_DRIVER_FILES') or os.getenv('VK_ICD_FILENAMES'):
        parser.error('Unset VK_DRIVER_FILES and VK_ICD_FILENAMES to use the installed Field driver')
    os.environ.update(AFIELD_VULKAN_DRIVER='kosmickrisp-mesh', AFIELD_TAILSCALE='off')
    os.chdir(ROOT)
    if args.check:
        with tempfile.TemporaryDirectory(prefix='arc-survey-') as directory:
            asyncio.run(launch(args, Path(directory)))
    else:
        workspace = args.workspace.expanduser().absolute()
        workspace.mkdir(parents=True, exist_ok=True)
        asyncio.run(launch(args, workspace))


if __name__ == '__main__':
    main()
