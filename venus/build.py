"""Build the Android 14 Xiaomi 11 edition with the local Android debug key."""
import argparse
import subprocess
import tempfile
import zipfile
from pathlib import Path

root = Path(__file__).resolve().parent
parser = argparse.ArgumentParser()
for name in ('jdk', 'build-tools', 'sdk-jar', 'ks'):
    parser.add_argument('--' + name, type=Path, required=True)
parser.add_argument('--output', type=Path, default=Path('SimControl-venus.apk'))
parser.add_argument('--zig', type=Path)
args = parser.parse_args()
jdk, bt, sdk = args.jdk, args.build_tools, args.sdk_jar

def run(*cmd):
    subprocess.run(cmd, check=True)

with tempfile.TemporaryDirectory(dir='.') as work:
    dest = Path(work)
    base = dest / 'base.apk'
    resources = dest / 'res.zip'
    aligned = dest / 'aligned.apk'
    if args.zig:
        run(args.zig, 'cc', '-target', 'aarch64-linux-musl', '-static', '-Os',
            '-ffunction-sections', '-fdata-sections', '-Wl,--gc-sections', '-s',
            root/'native/venus-country.c', '-o', root/'venus-country')
    run(bt/'aapt2.exe', 'compile', '--dir', root.parent/'res', '-o', resources)
    run(bt/'aapt2.exe', 'link', '-o', base, '-I', sdk, '--manifest', root/'AndroidManifest.xml', resources)
    api = root.parent/'libs/xposed-api-82.jar'
    run(jdk/'javac.exe', '-encoding', 'UTF-8', '--release', '8', '-cp', f'{sdk};{api}', '-d', dest,
        *root.glob('*.java'), *(root.parent/'src').rglob('*.java'))
    run(jdk/'java.exe', '-cp', bt/'lib/d8.jar', 'com.android.tools.r8.D8', '--min-api', '34',
        '--lib', sdk, '--classpath', api, '--output', dest, *dest.rglob('*.class'))
    with zipfile.ZipFile(base, 'a') as apk:
        apk.write(dest/'classes.dex', 'classes.dex')
        apk.write(root.parent/'assets/xposed_init', 'assets/xposed_init')
        apk.write(root/'venus-country', 'assets/native/venus-country')
        apk.write(root/'native/LICENSE', 'assets/native/LICENSE')
    run(bt/'zipalign.exe', '-f', '4', base, aligned)
    signer = (jdk/'java.exe', '-jar', bt/'lib/apksigner.jar')
    run(*signer, 'sign', '--ks', args.ks, '--ks-pass', 'pass:android', '--out', args.output, aligned)
    run(*signer, 'verify', '--verbose', args.output)
    run(bt/'zipalign.exe', '-c', '4', args.output)
    with zipfile.ZipFile(args.output) as apk:
        helper = apk.read('assets/native/venus-country')
        if helper != (root/'venus-country').read_bytes():
            raise RuntimeError('Native tool does not match the build input')
        for name in apk.namelist():
            if name.endswith('.dex') or name == 'assets/native/venus-country':
                payload = apk.read(name).lower()
                if any(key in payload for key in (b'/data/adb/modules/vowifix', b'/data/adb/vowifix',
                                                  b'io.iniwex.vowifix', b'vowifix-efs')):
                    raise RuntimeError(f'External VoWiFiX runtime dependency in {name}')
        print('Verified bundled diagnostics and runtime paths')
