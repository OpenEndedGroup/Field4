"""Open the editable Arc Survey in a private Field using the installed experimental ICD."""
import argparse
import asyncio
import os
from pathlib import Path
import shlex
import sys

import field_backdoor as field
from arc_survey_transcript import ARC, BOXES, ROOT, sources


async def check_errors(client):
    """Exercise the real box error handlers on a disposable document only."""
    async def expect(fragment, target):
        for _ in range(50):
            messages = [(e.get('uid'), str(e.get('payload'))) for e in client.event_log
                        if e.get('name') == 'output' and fragment in str(e.get('payload'))]
            if messages:
                if any(uid != target for uid, _ in messages):
                    raise RuntimeError(f"Misrouted {fragment}: {messages[0][0]}")
                print(f"Diagnostic on {target}: {fragment}")
                return
            await asyncio.sleep(0.1)
        raise RuntimeError(f"Missing {fragment} on {target}")

    draw = client.resolve_uid('@draw')
    # The driver sees no invalid submission. The box must receive a preflight error.
    code = (ARC / 'draw.kt').read_text().replace('work.x = layers',
        'work.x = renderer.device.meshShaderLimits!!.taskGroupLimit.toInt()/2 + 1\nwork.y = 2')
    await client.run_box(draw, property_name='code', value=code, timeout=30)
    await expect('Field preflight [VUID-vkCmdDrawMeshTasksEXT-TaskEXT-07325]', draw)
    # Make both stages agree on an oversized payload. Pipeline creation must
    # report a real validation-layer error and the native compiler's byte budget.
    for stage in ('task', 'mesh'):
        source = (ARC / (stage + '.glsl')).read_text().replace('jobs[256]', 'jobs[4096]')
        await client.set_string(draw, stage, source)
    await client.run_box(draw, property_name='code', value=None, timeout=30)
    await expect('VUID-RuntimeSpirv-maxTaskPayloadSize-08758', draw)
    await expect('KK task shader: payload', draw)


async def launch(args, workspace):
    logger = field.SessionLogger(field.LOG_ROOT, sys.argv[1:])
    client = field.FieldBackdoor(port=args.port, workspace=workspace,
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
        # Let Field own scratch lifetime so its last save cannot race directory removal.
        await client.open_document('ArcSurvey', scratch=args.check, timeout=90)
        if args.check and not client.scratch:
            raise RuntimeError('Arc Survey checks require a disposable scratch document')
        for alias, name, parent, x, y in BOXES:
            if client.document_existed:
                # Re-open without overwriting the artist's edits.
                client.box_aliases[alias] = client.resolve_box_token(name)
                continue
            await command('new-box', '--name', name, '--alias', alias,
                          '--x', x, '--y', y, '--w', 360, '--h', 92)
            if parent:
                await command('connect', '@' + parent, '@' + alias)
            for prop, path in sources(alias).items():
                await command('set', '@' + alias, prop, '--file', path)
        await command('launch', '@renderer', '--property', 'code')
        await command('wait-native-renderer', '@renderer', '--frames', 3, '--timeout', 20)
        await command('run', '@samples', '--property', 'code')
        await command('run', '@draw', '--property', 'code')
        if not args.check:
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
            if args.check_errors:
                await check_errors(client)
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
    parser.add_argument('--check-errors', action='store_true', help='Also check expected validation failures')
    parser.add_argument('--screenshot', type=Path)
    args = parser.parse_args()
    args.check = args.check or args.check_errors
    if os.getenv('VK_DRIVER_FILES') or os.getenv('VK_ICD_FILENAMES'):
        parser.error('Unset VK_DRIVER_FILES and VK_ICD_FILENAMES to use the installed Field driver')
    os.environ.update(AFIELD_VULKAN_DRIVER='kosmickrisp-mesh', AFIELD_TAILSCALE='off')
    os.chdir(ROOT)
    workspace = None
    if not args.check:
        path = args.workspace.expanduser().absolute()
        path.mkdir(parents=True, exist_ok=True)
        workspace = str(path)
    asyncio.run(launch(args, workspace))


if __name__ == '__main__':
    main()
