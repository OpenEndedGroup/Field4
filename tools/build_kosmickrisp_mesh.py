# /// script
# requires-python = ">=3.13,<3.14"
# dependencies = ["meson==1.12.1", "mako==1.4.3", "packaging==26.4", "pyyaml==6.0.5"]
# ///
"""Build and validate an opt-in Metal 4 ICD, never changing system driver discovery."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tarfile
import tempfile

from native_download_cache import native_download_cache

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = ROOT / 'optional/kosmickrisp-mesh'
PIN = json.loads((PACKAGE / 'pin.json').read_text())
LIB = 'libvulkan_kosmickrisp.dylib'
HOME = Path(os.environ.get('AFIELD_KK_MESH_HOME', Path.home() / '.afield/kosmickrisp-mesh')).absolute()


def run(*cmd, cwd=None, capture=False):
    return subprocess.run(cmd, cwd=cwd, check=True, text=True,
                          stdout=subprocess.PIPE if capture else None).stdout


def query(*cmd, cwd=None):
    return run(*cmd, cwd=cwd, capture=True).strip()


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def patches():
    for item in PIN['patches']:
        path = PACKAGE / 'patches' / item['file']
        if digest(path) != item['sha256']:
            raise ValueError(f'Checksum mismatch for {path}')
        yield path


def checkout(source, upstream):
    """Only work in a new private tree. Never reset a user checkout."""
    paths = list(patches())
    run('git', 'init', '-q', source)
    run('git', 'fetch', '--depth=1', '--no-tags', upstream, PIN['revision'], cwd=source)
    run('git', 'checkout', '--quiet', '--detach', PIN['revision'], cwd=source)
    for patch in paths:
        run('git', 'apply', '--index', '--whitespace=error', patch, cwd=source)
    if query('git', 'write-tree', cwd=source) != PIN['patchedTree']:
        raise ValueError('Patched Mesa tree differs from pin.json')
    # Give Mesa a stable, patch-specific Git identity for driverInfo and caches.
    env = dict(os.environ, GIT_AUTHOR_DATE='2000-01-01T00:00:00Z',
               GIT_COMMITTER_DATE='2000-01-01T00:00:00Z')
    subprocess.run(['git', '-c', 'user.name=Field build', '-c', 'user.email=build@localhost',
                    '-c', 'commit.gpgsign=false', '-c', 'core.hooksPath=/dev/null',
                    'commit', '-qm', 'Apply pinned KosmicKrisp series', '-m', 'Generated-by: LLM'],
                   cwd=source, env=env, check=True)


def private_translator(work, llvm):
    """LLVM 23 fallback for Macs with Homebrew's older translator still linked."""
    sha = PIN['translator23BottleSha256']
    cache = native_download_cache('kosmickrisp-mesh')
    cache.mkdir(parents=True, exist_ok=True)
    archive = cache / (sha + '.tar.gz')
    if not archive.is_file() or digest(archive) != sha:
        with tempfile.NamedTemporaryFile(dir=cache) as f:
            run('curl', '-fsSL', '--retry', '3', '-H', 'Authorization: Bearer QQ==',
                'https://ghcr.io/v2/homebrew/core/spirv-llvm-translator/blobs/sha256:' + sha,
                '-o', f.name)
            if digest(Path(f.name)) != sha:
                raise ValueError('Unexpected Homebrew translator digest')
            shutil.copyfile(f.name, archive)
    with tarfile.open(archive) as files:
        files.extractall(work, filter='data')
    base = work / 'spirv-llvm-translator/23.1.4'
    lib = base / 'lib/libLLVMSPIRVLib.23.1.dylib'
    run('install_name_tool', '-id', lib, '-change',
        '@@HOMEBREW_PREFIX@@/opt/llvm/lib/libLLVM.23.1.dylib',
        llvm / 'lib/libLLVM.23.1.dylib', lib)
    run('codesign', '--force', '--sign', '-', lib)
    pc = base / 'lib/pkgconfig/LLVMSPIRVLib.pc'
    pc.write_text(pc.read_text().replace('@@HOMEBREW_CELLAR@@', str(work)))
    return pc.parent


def toolchain(work):
    if platform.system() != 'Darwin' or platform.machine() != 'arm64' or int(platform.mac_ver()[0].split('.')[0]) < 26:
        raise ValueError('Requires native Apple silicon and macOS 26 or later')
    for exe in ('brew', 'git', 'xcrun', 'ninja', 'pkg-config', 'meson'):
        if not shutil.which(exe):
            raise ValueError(f'Missing {exe}. See optional/kosmickrisp-mesh/README.md')
    sdks = sorted((Path.home() / 'VulkanSDK').glob('*/macOS'),
                  key=lambda p: tuple(int(v) for v in p.parent.name.split('.') if v.isdigit()), reverse=True)
    sdk = Path(os.environ['VULKAN_SDK']) if os.getenv('VULKAN_SDK') else next(iter(sdks), None)
    if not sdk or not all((sdk / f).exists() for f in ('bin/glslangValidator', 'bin/spirv-val',
            'lib/libvulkan.1.dylib', 'share/vulkan/explicit_layer.d/VkLayer_khronos_validation.json')):
        raise ValueError('Install LunarG Vulkan SDK 1.4.363+ with validation and shader tools or set VULKAN_SDK')
    os.environ['VULKAN_SDK'] = str(sdk)
    opt = Path(query('brew', '--prefix')) / 'opt'
    llvm = Path(os.environ.get('LLVM_PREFIX', opt / 'llvm'))
    if not (opt / 'bison/bin/bison').exists() or not (llvm / 'bin/llvm-config').exists():
        raise ValueError('Install Homebrew bison and llvm')
    major = query(llvm / 'bin/llvm-config', '--version').split('.')[0]
    os.environ['PATH'] = f"{Path(sys.executable).parent}:{opt}/bison/bin:/usr/bin:{llvm}/bin:" + os.environ['PATH']
    os.environ['LLVM_CONFIG'] = str(llvm / 'bin/llvm-config')
    os.environ['PKG_CONFIG_PATH'] = f"{sdk}/lib/pkgconfig:" + os.environ.get('PKG_CONFIG_PATH', '')
    def translator_matches():
        return subprocess.run(['pkg-config', '--exists', f'LLVMSPIRVLib >= {major}',
                               f'LLVMSPIRVLib < {int(major)+1}']).returncode == 0
    if not translator_matches() and major == '23':
        print('Staging pinned LLVM 23 translator for this build only', flush=True)
        pc = private_translator(work, llvm)
        os.environ['PKG_CONFIG_PATH'] = f"{pc}:" + os.environ['PKG_CONFIG_PATH']
    if not translator_matches():
        raise ValueError(f'Install matching spirv-llvm-translator for LLVM {major} or set LLVM_PREFIX and PKG_CONFIG_PATH')


def validate(tests, work, stage):
    os.environ.update(VK_DRIVER_FILES=str(stage / 'icd.json'), MESA_KK_DIRECT_MESH='1',
                      MESA_SHADER_CACHE_DISABLE='true', MTL_DEBUG_LAYER='1')
    run('xcrun', 'clang', tests / 'profiles.c', '-o', work / 'profiles')
    run(work / 'profiles')
    run('xcrun', 'clang++', '-std=c++17', '-fobjc-arc', '-framework', 'Foundation',
        '-framework', 'Metal', tests / 'metal.mm', '-o', work / 'survey')
    report = json.loads(query(work / 'survey'))
    run('bash', tests / 'run.sh', 'all', cwd=work)
    report.update(patchedTree=PIN['patchedTree'], revision=PIN['revision'], sha256=digest(stage / LIB))
    (stage / 'survey.json').write_text(json.dumps(report, indent=2) + '\n')


def install(work, upstream):
    toolchain(work)
    src = work / 'mesa'
    checkout(src, upstream)
    build = work / 'build'
    run('meson', 'setup', build, src, '-Dbuildtype=debugoptimized', '-Dplatforms=macos',
        '-Dvulkan-drivers=kosmickrisp', '-Dgallium-drivers=', '-Dopengl=false',
        '-Dzstd=disabled', '--prefer-static')
    run('ninja', '-C', build, '-j', str(min(8, os.cpu_count() or 1)))
    output = build / 'src/kosmickrisp/vulkan'
    manifest = json.loads(next(output.glob('*devenv_icd*.json')).read_text())
    manifest['ICD']['library_path'] = './' + LIB
    stage = work / 'driver'
    stage.mkdir()
    shutil.copy2(output / LIB, stage / LIB)
    for line in query('otool', '-L', stage / LIB).splitlines()[2:]:
        if not line.strip().startswith(('/usr/lib/', '/System/Library/')):
            raise ValueError(f'Non-system runtime dependency {line}')
    (stage / 'icd.json').write_text(json.dumps(manifest, indent=2) + '\n')
    validate(src / 'src/kosmickrisp/tests/direct-mesh', work, stage)
    # Promote only the tested pair. Existing processes keep their original files.
    version = HOME / (PIN['patchedTree'][:12] + '-' + work.name)
    stage.rename(version)
    link = work / 'current'
    link.symlink_to(version.name)
    link.replace(HOME / 'current')
    print(f'Installed {version}. Restart with AFIELD_VULKAN_DRIVER=kosmickrisp-mesh ./field.sh')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', default=os.environ.get('AFIELD_MESA_SOURCE', PIN['source']))
    args = parser.parse_args()
    try:
        HOME.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(prefix='build-', dir=HOME) as temp:
            install(Path(temp), args.source)
    except (ValueError, OSError, subprocess.CalledProcessError) as exc:
        sys.exit(f'KosmicKrisp build failed: {exc}')
