"""仅链接框架 Manifest 和 JNI 库；跳过会生成 R.class 的 Android Gradle 插件。"""
import argparse
import os
import subprocess
import xml.etree.ElementTree as ET
from tempfile import TemporaryDirectory
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

HERE = Path(__file__).resolve().parent
BUILD = HERE.parents[2] / 'build'
SDK = Path(os.environ['ANDROID_HOME'])
TOOLS = SDK / 'build-tools/35.0.0'
EXE = '.exe' if os.name == 'nt' else ''


def run(*args):
    subprocess.run([str(arg) for arg in args], check=True)


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--cpp-catalog', action='store_true', help='打包独立的 C++ 目录')
    cpp = cli.parse_args().cpp_catalog
    if cpp:
        libs = [BUILD / 'cpp-catalog-host' / abi / 'libUiHost.so' for abi in ('arm64-v8a','armeabi-v7a')]
        if not all(lib.is_file() for lib in libs):
            raise SystemExit('请先执行 python tools/build.py --cpp-catalog --cpp-host')
    else:
        libs = sorted((BUILD / 'hostlibs').glob('*/libUiHost.so'))
        if not libs:
            raise SystemExit('请先执行 python tools/build.py --host-libs')
    prefix = 'cpp-catalog' if cpp else 'empty'
    unsigned, aligned, apk = [BUILD / f'{prefix}-{kind}.apk' for kind in ('unsigned','aligned','debug')]
    with TemporaryDirectory(dir=BUILD) as tmp:
        manifest = HERE / 'AndroidManifest.xml'
        if cpp:
            android = 'http://schemas.android.com/apk/res/android'
            ET.register_namespace('android', android)
            tree = ET.parse(manifest)
            tree.getroot().set('package', 'dev.rnaml.host.cppcatalog')
            tree.find('application').set(f'{{{android}}}label', 'Rn UI Catalog C++')
            manifest = Path(tmp) / 'AndroidManifest.xml'
            tree.write(manifest, encoding='utf-8')
        run(TOOLS / ('aapt2'+EXE), 'link', '-I', SDK / 'platforms/android-35/android.jar',
            '--manifest', manifest, '-o', unsigned)
    with ZipFile(unsigned, 'a', ZIP_DEFLATED) as z:
        for lib in libs:
            z.write(lib, 'lib/' + lib.parent.name + '/' + lib.name)
    run(TOOLS / ('zipalign'+EXE), '-f', '4', unsigned, aligned)
    key = BUILD / 'empty-debug.keystore'
    if not key.exists():
        run('keytool', '-genkeypair', '-keystore', key, '-alias', 'androiddebugkey', '-storepass', 'android',
            '-keypass', 'android', '-keyalg', 'RSA', '-validity', '3650', '-dname', 'CN=Android Debug')
    run('java', '-jar', TOOLS / 'lib/apksigner.jar', 'sign', '--ks', key, '--ks-pass', 'pass:android',
        '--out', apk, aligned)
    with ZipFile(apk) as z:
        if any(name.endswith('.dex') for name in z.namelist()):
            raise SystemExit('宿主意外携带了 DEX')
        print(f'{apk} : 0 DEX, {len(libs)} ABI')
    unsigned.unlink()
    aligned.unlink()
