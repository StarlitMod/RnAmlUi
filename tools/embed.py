"""把插件页面和生产 JAR 一起编成一份只读内嵌 UI。"""
import argparse
import os
import re
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile


def sdk():
    home = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
    if not home:
        raise SystemExit('请设置 ANDROID_HOME')
    return Path(home).resolve()


def run(*args):
    subprocess.run([str(a) for a in args], check=True)


def javac(sources, output, platform=35, deps=()):
    android = sdk() / f'platforms/android-{platform}/android.jar'
    if not android.is_file():
        raise SystemExit(f'缺少 {android}')
    output.mkdir(parents=True, exist_ok=True)
    # 让 java.* 也受 Android 平台约束。编译器需要的 lambda 桩不进入产物，D8 负责降级。
    boot = os.pathsep.join(map(str, [android, sdk() / 'build-tools/35.0.0/core-lambda-stubs.jar']))
    run('javac', '-source', '8', '-target', '8', '-Xlint:-options', '-encoding', 'UTF-8', '-proc:none',
        '-bootclasspath', boot, '-classpath', os.pathsep.join(map(str, deps)) or output,
        '-d', output, *sorted(sources))


def jar(classes, dest):
    with ZipFile(dest, 'w') as archive:
        for file in sorted(classes.rglob('*.class')):
            archive.write(file, file.relative_to(classes).as_posix())


def embed(src, library, entry, out, cpp=False):
    if not re.fullmatch(r'[a-zA-Z_]\w*(?:\.[a-zA-Z_]\w*)+', entry, re.ASCII):
        raise SystemExit('ENTRY 必须是页面类的完整包名和类名')
    if cpp and not src.is_file():
        raise SystemExit('--cpp 需要已打包的 C++ 组件包，不能嵌入页面目录')
    out.parent.mkdir(exist_ok=True, parents=True)
    if src.is_file():
        # 由汇编器直接嵌入构建产物，避免将数 MB 的资源包展开成 C++ 整数列表。
        import hashlib
        from material import verify
        bridge = verify(src, entry, cpp)
        payload = src.read_bytes()
        name = hashlib.sha256(payload).hexdigest()
        if any(c in src.resolve().as_posix() for c in ('"', '\n', '\r')):
            raise SystemExit('组件包路径不能包含引号或换行')
        out.write_text(f'''#define RN_MATERIAL_PAYLOAD 1
static constexpr char kEntry[] = "{entry}";
static constexpr char kPackage[] = "/{name}.apk";
static constexpr char kBridge[] = "{bridge}";
extern "C" const unsigned char kUiDex[{len(payload)}];
asm(R"rn(.pushsection .rodata
.balign 16
.local kUiDex
kUiDex:
.incbin "{src.resolve().as_posix()}"
.popsection
)rn");
''', encoding='utf-8')
        return
    with TemporaryDirectory(dir=out.parent) as work:
        tmp = Path(work)
        classes = tmp / 'classes'
        javac(src.rglob('*.java'), classes, deps=[library])
        if not (classes / (entry.replace('.', '/') + '.class')).is_file():
            raise SystemExit(f'未在页面源码中找到 {entry}')
        pages = tmp / 'pages.jar'
        jar(classes, pages)
        run('java', '-cp', sdk() / 'build-tools/35.0.0/lib/d8.jar', 'com.android.tools.r8.D8',
            '--release', '--min-api', 21, '--lib', sdk() / 'platforms/android-35/android.jar',
            '--output', tmp, library, pages)
        if len(list(tmp.glob('*.dex'))) != 1:
            raise SystemExit('API 26 入口要求单 DEX，请缩减页面依赖')
        dex = (tmp / 'classes.dex').read_bytes()
        if not dex.startswith(b'dex\n035\0'):
            raise SystemExit('预期 API 21 兼容的 DEX 035')
        body = '\n'.join(','.join(map(str, dex[i:i+32])) + ',' for i in range(0, len(dex), 32))
        generated = tmp / 'UiPayload.h'
        generated.write_text(f'static constexpr char kEntry[] = "{entry}";\n'
                             'alignas(8) static constexpr unsigned char kUiDex[] = {\n' + body + '\n};\n', encoding='ascii')
        generated.replace(out)
        print(f'{entry}: {len(dex)} bytes')


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--cpp', action='store_true', help='要求组件包使用 C++ 面板模式')
    cli.add_argument('src', type=Path)
    cli.add_argument('library', type=Path)
    cli.add_argument('entry')
    cli.add_argument('out', type=Path)
    embed(**vars(cli.parse_args()))
