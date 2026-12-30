"""仅链接框架 Manifest 和 JNI 库；跳过会生成 R.class 的 Android Gradle 插件。"""
import os
import subprocess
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
    libs = sorted((BUILD / 'hostlibs').glob('*/libUiHost.so'))
    if not libs:
        raise SystemExit('请先执行 python tools/build.py --host-libs')
    unsigned, aligned, apk = [BUILD / name for name in ('empty-unsigned.apk','empty-aligned.apk','empty-debug.apk')]
    run(TOOLS / ('aapt2'+EXE), 'link', '-I', SDK / 'platforms/android-35/android.jar',
        '--manifest', HERE / 'AndroidManifest.xml', '-o', unsigned)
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
