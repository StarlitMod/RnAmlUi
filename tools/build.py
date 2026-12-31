"""从生产 SDK 构建 AML 示例。验证宿主可选，不影响发布包。"""
import argparse
import os
import shutil
import sys
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_DEFLATED
from embed import javac, jar, run, sdk

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / 'build'
SDK = BUILD / 'sdk'
ABIS = {'arm64-v8a': '64', 'armeabi-v7a': '32'}
# 示例目录对应的组件包、原生库前缀和发布包。
DEMOS = {
    'aml': (BUILD / 'catalog.apk', 'RnUiDemo', 'RnAmlUi-demo.zip'),
    'cpp': (BUILD / 'panel.apk', 'RnPanel', 'RnAmlUi-cpp-demo.zip'),
    'cpp-catalog': (BUILD / 'cpp-catalog.apk', 'RnCatalog', 'RnAmlUi-cpp-catalog.zip'),
}


def export_sdk(check21):
    sources = list((ROOT / 'ui/src').rglob('*.java'))
    with TemporaryDirectory(dir=BUILD) as work:
        tmp = Path(work)
        classes = tmp / 'classes'
        javac(sources, classes)
        if check21:
            # 新系统专用代码集中在 WindowCompat，其余源码只许用 5.0 已有的 Android API。
            compat = tmp / 'compat/dev/rnaml/ui'
            compat.mkdir(parents=True)
            for part in (classes / 'dev/rnaml/ui').glob('WindowCompat*.class'):
                shutil.copy(part, compat)
            base = [p for p in sources if p.name != 'WindowCompat.java']
            javac(base, tmp / 'api21', 21, [tmp / 'compat'])
            print('Android 21: UI OK')
        library = tmp / 'rn-aml-ui.jar'
        jar(classes, library)
        files = {name: ROOT / name for name in ('native/UiLoader.cpp', 'native/RnAmlUi.h',
                                                'native/RnAmlPanel.h', 'native/RnAmlPanel.cpp',
                                                'native/RnAmlView.h', 'native/RnAmlView.cpp',
                                                'native/RnJava.h', 'native/RnJava.cpp',
                                                'cmake/RnAmlUi.cmake', 'tools/embed.py', 'tools/PanelPage.java.in')}
        files['lib/rn-aml-ui.jar'] = library
        for name in ('material/build.gradle', 'material/settings.gradle', 'material/gradle.properties',
                     'material/AndroidManifest.xml', 'tools/material.py'):
            files[name] = ROOT / name
        for folder in ('material/java', 'material/res', 'tools/cpp'):
            for file in (ROOT / folder).rglob('*'):
                if file.is_file():
                    files[file.relative_to(ROOT).as_posix()] = file
        for name in ('README.md', 'docs/接入与原理.md', 'docs/验证与排错.md',
                     'third_party/Apache-2.0.txt', 'third_party/NOTICE.txt'):
            files[name] = ROOT / name
        with ZipFile(BUILD / 'RnAmlUi-sdk.zip', 'w', ZIP_DEFLATED) as out:
            for name, path in files.items():
                out.write(path, name)
        with ZipFile(BUILD / 'RnAmlUi-sdk.zip') as archive:
            archive.extractall(SDK)
    print(f'SDK: {SDK}')


def native(abi, host, demo='aml'):
    tools = sdk() / 'cmake/3.22.1/bin'
    suffix = '.exe' if os.name == 'nt' else ''
    cmake = tools / ('cmake' + suffix)
    ndk = sdk() / 'ndk/25.2.9519653'
    host_dir = 'cpp-catalog-host' if demo == 'cpp-catalog' else 'host'
    folder = BUILD / (host_dir if host else demo) / abi
    package, prefix, _ = DEMOS[demo]
    source = ROOT / 'demo' / demo
    run(cmake, '-G', 'Ninja', '-S', source, '-B', folder,
        '-DCMAKE_BUILD_TYPE=Release', '-DANDROID_PLATFORM=android-21', '-DANDROID_STL=c++_static',
        f'-DANDROID_ABI={abi}', f'-DCMAKE_TOOLCHAIN_FILE={ndk / "build/cmake/android.toolchain.cmake"}',
        f'-DCMAKE_MAKE_PROGRAM={tools / ("ninja" + suffix)}', f'-DPython3_EXECUTABLE={sys.executable}',
        f'-DRN_UI_SDK={SDK}', f'-DRN_MATERIAL_APK={package}',
        *([f'-DRN_TEST_HOST={"ON" if host else "OFF"}'] if demo in ('aml', 'cpp-catalog') else []))
    run(cmake, '--build', folder, '--parallel', 4)
    name = 'libUiHost.so' if host else f'lib{prefix}{ABIS[abi]}.so'
    file = folder / name
    data = file.read_bytes()
    if data[:4] != b'\x7fELF' or int.from_bytes(data[18:20], 'little') != {'arm64-v8a':183, 'armeabi-v7a':40, 'x86_64':62}[abi]:
        raise ValueError(f'{file}: ELF 架构错误')
    if data.count(package.read_bytes()) != 1:
        raise ValueError(f'{file}: 未找到唯一的组件包')
    if host and demo == 'aml':
        dest = BUILD / 'hostlibs' / abi
        dest.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(file, dest / name)
    return file


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--check21', action='store_true', help='额外使用 API 21 android.jar 编译')
    cli.add_argument('--sdk-only', action='store_true', help='仅导出 SDK')
    cli.add_argument('--host-libs', action='store_true', help='也构建测试宿主所用的原生库')
    demos = cli.add_mutually_exclusive_group()
    demos.add_argument('--cpp-demo', dest='demo', action='store_const', const='cpp', help='改为构建纯 C++ 接入示例')
    demos.add_argument('--cpp-catalog', dest='demo', action='store_const', const='cpp-catalog', help='改为构建纯 C++ 组件目录示例')
    cli.set_defaults(demo='aml')
    cli.add_argument('--cpp-host', action='store_true', help='同时构建双 ARM C++ 目录独立测试 APK')
    args = cli.parse_args()
    if args.cpp_host and (args.demo != 'cpp-catalog' or args.sdk_only):
        cli.error('--cpp-host 需要与 --cpp-catalog 一起使用，不能只导出 SDK')
    BUILD.mkdir(exist_ok=True)
    export_sdk(args.check21)
    if args.host_libs or (not args.sdk_only and args.demo == 'aml'):
        run(sys.executable, SDK / 'tools/material.py', ROOT / 'demo/aml/java',
            'dev.rnaml.demo.DemoPage', DEMOS['aml'][0], '--res', ROOT / 'demo/aml/res')
    if not args.sdk_only:
        package, _, archive_name = DEMOS[args.demo]
        if args.demo == 'cpp':
            run(sys.executable, SDK / 'tools/material.py', '--cpp', 'dev.rnaml.cppdemo.SettingsPage', package,
                '--dependency', 'com.google.code.gson:gson:2.10.1', '--relocate', 'com.google.gson')
        elif args.demo == 'cpp-catalog':
            run(sys.executable, SDK / 'tools/material.py', '--cpp', 'dev.rnaml.cppcatalog.CatalogPage', package,
                '--res', ROOT / 'demo/aml/res')
        files = [native(abi, False, args.demo) for abi in ABIS]
        archive = BUILD / archive_name
        with ZipFile(archive, 'w', ZIP_DEFLATED) as out:
            for file in files:
                out.write(file, 'mods/' + file.name)
            out.write(ROOT / 'third_party/aml/LICENSE', 'AML-LICENSE.txt')
            out.write(ROOT / 'third_party/Apache-2.0.txt', 'Apache-2.0.txt')
            out.write(ROOT / 'third_party/NOTICE.txt', 'NOTICE.txt')
            out.write(package.with_suffix('.dependencies.txt'), 'dependencies.txt')
        print('AML:', archive)
    if args.cpp_host:
        for arch in ABIS:
            native(arch, True, 'cpp-catalog')
        run(sys.executable, ROOT / 'samples/hosts/empty/build.py', '--cpp-catalog')
    if args.host_libs:
        for arch in [*ABIS, 'x86_64']:
            native(arch, True)
