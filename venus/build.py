"""Build the Xiaomi 11 edition on Linux or Windows."""
import argparse
import os
import subprocess
import tempfile
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path

root = Path(__file__).resolve().parent
parser = argparse.ArgumentParser()
for name in ('jdk', 'build-tools', 'sdk-jar'):
    parser.add_argument('--' + name, type=Path, required=True)
signing = parser.add_mutually_exclusive_group(required=True)
signing.add_argument('--ks', type=Path)
signing.add_argument('--unsigned', action='store_true')
parser.add_argument('--output', type=Path, default=Path('SimControl-venus.apk'))
parser.add_argument('--zig', type=Path, required=True)
args = parser.parse_args()
jdk, bt, sdk = args.jdk, args.build_tools, args.sdk_jar
suffix = '.exe' if os.name == 'nt' else ''
java, javac = jdk/('java'+suffix), jdk/('javac'+suffix)
aapt2, zipalign = bt/('aapt2'+suffix), bt/('zipalign'+suffix)

def run(*cmd):
    subprocess.run(cmd, check=True)

with tempfile.TemporaryDirectory(dir='.') as work:
    dest = Path(work)
    base = dest / 'base.apk'
    resources = dest / 'res.zip'
    aligned = dest / 'aligned.apk'
    native = dest/'venus-country'
    run(args.zig, 'cc', '-target', 'aarch64-linux-musl', '-static', '-Os',
        '-ffunction-sections', '-fdata-sections', '-Wl,--gc-sections', '-s',
        root/'native/venus-country.c', '-o', native)
    manifest = root/'AndroidManifest.xml'
    package = ET.parse(manifest).getroot().attrib['package']
    target = dest/'BuildTarget.java'
    target.write_text('package io.github.wificalling.simcontrol;\n'
                      'final class BuildTarget { static final String PACKAGE = "' + package + '"; }\n',
                      encoding='utf-8')
    venus_res = dest/'venus-res.zip'
    run(aapt2, 'compile', '--dir', root.parent/'res', '-o', resources)
    run(aapt2, 'compile', '--dir', root/'res', '-o', venus_res)
    run(aapt2, 'link', '-o', base, '-I', sdk, '--manifest', manifest, resources, venus_res)
    api = root.parent/'libs/xposed-api-82.jar'
    run(javac, '-encoding', 'UTF-8', '--release', '8', '-cp', os.pathsep.join(map(str, (sdk, api))), '-d', dest,
        target, *sorted(root.glob('*.java')),
        *sorted(p for p in (root.parent/'src').rglob('*.java') if p.name != 'BuildTarget.java'))
    run(java, '-cp', bt/'lib/d8.jar', 'com.android.tools.r8.D8', '--min-api', '34',
        '--lib', sdk, '--classpath', api, '--output', dest, *sorted(dest.rglob('*.class')))
    with zipfile.ZipFile(base, 'a') as apk:
        apk.write(dest/'classes.dex', 'classes.dex')
        apk.write(root.parent/'assets/xposed_init', 'assets/xposed_init')
        apk.write(native, 'assets/native/venus-country')
        apk.write(root/'native/LICENSE', 'assets/native/LICENSE')
    run(zipalign, '-f', '4', base, args.output if args.unsigned else aligned)
    if args.ks:
        signer = (java, '-jar', bt/'lib/apksigner.jar')
        password = 'env:VENUS_STORE_PASSWORD' if 'VENUS_STORE_PASSWORD' in os.environ else 'pass:android'
        run(*signer, 'sign', '--ks', args.ks, '--ks-pass', password, '--out', args.output, aligned)
        run(*signer, 'verify', '--verbose', args.output)
    run(zipalign, '-c', '4', args.output)
    with zipfile.ZipFile(args.output) as apk:
        helper = apk.read('assets/native/venus-country')
        if helper != native.read_bytes():
            raise RuntimeError('Native tool does not match the build input')
        for name in apk.namelist():
            if name.endswith('.dex') or name == 'assets/native/venus-country':
                payload = apk.read(name).lower()
                if any(key in payload for key in (b'/data/adb/modules/vowifix', b'/data/adb/vowifix',
                                                  b'io.iniwex.vowifix', b'vowifix-efs')):
                    raise RuntimeError(f'External VoWiFiX runtime dependency in {name}')
        print('Verified bundled diagnostics and runtime paths')
