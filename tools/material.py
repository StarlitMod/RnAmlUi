"""将独立工程的类、服务和资源一起迁移到入口专属包，再交给 D8。"""
import argparse
import hashlib
import json
import os
import re
import shutil
import struct
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_DEFLATED, ZIP_STORED
from embed import run, sdk

ROOT = Path(__file__).resolve().parents[1]
ROOTS = ('com.google.android.material', 'com.google.common', 'com.google.errorprone',
         'android.support', 'androidx', 'kotlinx', 'kotlin', 'org.jetbrains', 'org.intellij',
         'org.jspecify', 'dev.rnaml.ui', 'dev.rnaml.material')


METADATA = 'META-INF/rnaml-ui.json'
PACKAGE = re.compile(r'[a-zA-Z_]\w*(?:\.[a-zA-Z_]\w*)*', re.ASCII)


def mapping(entry, relocate=()):
    if not PACKAGE.fullmatch(entry) or '.' not in entry:
        raise ValueError('入口必须是完整 Java 类名')
    # 同长度 ASCII 别名使二进制 XML 和资源表的字符串池偏移保持不变。
    alphabet = 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789'
    names = {}
    for key in sorted(set(ROOTS).union(relocate), key=lambda k: (-len(k), k)):
        if not PACKAGE.fullmatch(key) or (key not in ROOTS and key.split('.')[0] in ('java','javax','android','dalvik')):
            raise ValueError('无效或属于系统的重定位包根：'+key)
        if entry.startswith(key+'.'):
            raise ValueError('入口不能占用库的命名空间：'+key)
        source = (entry + ':' + key).encode()
        seed = hashlib.sha256(source).digest() if len(key) <= 32 else hashlib.shake_256(source).digest(len(key))
        names[key] = ''.join(alphabet[b % (62 if i else 26)] for i,b in enumerate(seed[:len(key)]))
    if len(set(names.values())) != len(names) or set(names.values()).intersection(names):
        raise ValueError('依赖别名重复')
    return names


def metadata(entry, cpp, names):
    return {'version': 1, 'entry': entry, 'cpp': cpp, 'relocations': names}


def read_rules(z, entry, cpp):
    # 旧包没有元数据，沿用原 Java 校验；新 C++ 桥必须匹配明确的构建模式。
    if METADATA not in z.NameToInfo:
        if cpp:
            raise ValueError('旧组件包缺少 --cpp 元数据，请重新打包')
        return mapping(entry), False
    info = json.loads(z.read(METADATA))
    roots = info.get('relocations') if isinstance(info, dict) else None
    if not isinstance(roots, dict) or not isinstance(info.get('cpp'), bool):
        raise ValueError('组件包重定位元数据无效')
    names = mapping(entry, roots)
    if info != metadata(entry, info['cpp'], names):
        raise ValueError('组件包入口或重定位规则不一致')
    if cpp is not None and cpp != info['cpp']:
        raise ValueError('组件包与嵌入参数的 --cpp 模式不一致')
    return names, info['cpp']


def renamer(names, sep):
    table = {k.replace('.', sep).encode()+sep.encode(): v.encode()+sep.encode() for k,v in names.items()}
    # JVM 类型描述符前会有 L，方法参数还可能紧跟基本类型；不要替换业务包中间的同名片段。
    boundary = rb'(?<![\w$./])' if sep == '.' else rb'(?:(?<![\w$./])|(?<=L))'
    pattern = re.compile(boundary + b'(?:' + b'|'.join(map(re.escape,table)) + b')')
    return lambda b: pattern.sub(lambda m: table[m[0]], b)


def resource_names(data, names):
    # 仅遍历二进制 XML 或 ARSC 顶层字符串池。长度前缀可能恰好是字母或数字。
    dot = renamer(names, '.')
    if not data.startswith((b'\x03\0', b'\x02\0')):
        return dot(data)
    out = bytearray(data)
    pos = struct.unpack_from('<H', data, 2)[0]
    while pos < len(data):
        kind, header, size = struct.unpack_from('<HHI', data, pos)
        if header < 8 or size < header or pos + size > len(data):
            raise ValueError('资源块长度错误')
        if kind == 1:
            count, _, flags, start = struct.unpack_from('<4I', data, pos+8)
            for i in range(count):
                at = pos + start + struct.unpack_from('<I', data, pos+header+4*i)[0]
                if flags & 0x100:
                    at += 2 if data[at] & 128 else 1
                    at += 2 if data[at] & 128 else 1
                    end = data.index(b'\0', at, pos+size)
                    out[at:end] = dot(data[at:end])
                else:
                    length = struct.unpack_from('<H', data, at)[0]
                    at += 2
                    if length & 0x8000:
                        length = ((length & 0x7fff) << 16) | struct.unpack_from('<H',data,at)[0]
                        at += 2
                    end = at + 2*length
                    text = data[at:end].decode('utf-16le','surrogatepass')
                    out[at:end] = dot(text.encode('utf8','surrogatepass')).decode('utf8','surrogatepass').encode('utf-16le','surrogatepass')
        pos += size
    return out


def rewrite_class(data, slash, dot):
    # 只处理常量池的 UTF8 项，不在字节码或数值常量中搜替换。
    sizes = {3:4,4:4,5:8,6:8,7:2,8:2,9:4,10:4,11:4,12:4,15:3,16:2,17:4,18:4,19:2,20:2}
    out = bytearray(data)
    at, i, count = 10, 1, int.from_bytes(data[8:10], 'big')
    while i < count:
        tag = data[at]
        at += 1
        if tag == 1:
            size = int.from_bytes(data[at:at+2], 'big')
            at += 2
            out[at:at+size] = dot(slash(data[at:at+size]))
            at += size
        else:
            at += sizes[tag]
        i += 2 if tag in (5,6) else 1
    return out


def check_content(name, archive):
    if name.lower().endswith(('.so', '.dll', '.dylib', '.dex')):
        raise ValueError(f'{archive} 包含额外原生库或预编译 DEX，无法独立加载：{name}')


def dependencies(values):
    result = []
    for value in values:
        if re.fullmatch(r'[\w.-]+:[\w.-]+:[\w.+-]+', value, re.ASCII):
            result.append(value)
            continue
        path = Path(value).resolve()
        if path.suffix.lower() not in ('.jar', '.aar') or not path.is_file():
            raise ValueError('依赖须为 group:artifact:version 或本地 JAR/AAR：'+value)
        with ZipFile(path) as archive:
            for name in archive.namelist():
                check_content(name, path)
        result.append(str(path))
    return result


def classes(path):
    if path.is_dir():
        for f in path.rglob('*.class'):
            yield f.relative_to(path).as_posix(), f.read_bytes()
    else:
        with ZipFile(path) as z:
            for n in z.namelist():
                check_content(n, path)
                if n.endswith('.class') and not n.startswith('META-INF/') and n != 'module-info.class':
                    yield n, z.read(n)


def dex_text(data, index):
    table = struct.unpack_from('<I', data, 60)[0]
    pos = struct.unpack_from('<I', data, table+4*index)[0]
    while data[pos] & 128: pos += 1
    return data[pos+1:data.index(b'\0',pos+1)]


def types(data):
    def u(pos): return struct.unpack_from('<I',data,pos)[0]
    refs = [dex_text(data,u(u(68)+4*i)) for i in range(u(64))]
    return refs, {refs[u(u(100)+32*i)] for i in range(u(96))}


def verify(file, entry, cpp=None):
    defined = set()
    with ZipFile(file) as z:
        names, cpp = read_rules(z, entry, cpp)
        ui = names['dev.rnaml.ui']
        bridge = ui + '.Ui'
        old = tuple(('L'+key.replace('.','/')+'/').encode() for key in names)
        dot = renamer(names, '.')
        z.getinfo('resources.arsc')
        for n in z.namelist():
            if re.fullmatch(r'classes[0-9]*\.dex',n):
                data = z.read(n)
                refs, found = types(data)
                leaks = [s for s in refs if s.lstrip(b'[').startswith(old)]
                if leaks or defined.intersection(found):
                    raise ValueError(f'{n} 仍有原始类型或重复定义：{leaks[:4]}')
                defined.update(found)
                for i in range(struct.unpack_from('<I',data,56)[0]):
                    text = dex_text(data,i)
                    if dot(text) != text:
                        raise ValueError(f'{n} 仍包含原包名字符串：{text[:120]}')
                continue
            check_content(n, file)
            if n.endswith(('.xml','.arsc')) or n.startswith('META-INF/services/'):
                data = z.read(n)
                service = n.removeprefix('META-INF/services/').encode()
                if resource_names(data,names) != data or dot(service) != service:
                    raise ValueError(f'资源未迁移：{n}')
        allowed = tuple(('L'+root.replace('.','/')+'/').encode() for root in
                        [*names.values(), entry.rsplit('.',1)[0]])
        unknown = sorted(t for t in defined if not t.startswith(allowed))
        if unknown:
            raise ValueError(f'未隔离的类，请补充依赖包名或将页面放在入口包内：{unknown[:5]}')
        required = [entry, bridge, names['com.google.android.material']+'.button.MaterialButton']
        if cpp:
            required.extend(ui+'.'+cls for cls in ('JavaBridge', 'CppRenderer', 'Relocations'))
        for cls in required:
            if ('L'+cls.replace('.','/')+';').encode() not in defined:
                raise ValueError('缺少类定义：'+cls)
    print(f'{len(defined)} classes, bridge={bridge}, original dependency types=0')
    return bridge


def compare_host(file, host):
    def definitions(apk):
        with ZipFile(apk) as z:
            return set().union(*(types(z.read(n))[1] for n in z.namelist()
                                 if re.fullmatch(r'classes[0-9]*\.dex', n)))
    plugin, other = definitions(file), definitions(host)
    overlap = plugin & other
    if overlap:
        raise ValueError(f'宿主与插件存在同名类：{sorted(overlap)[:5]}')
    print(f'{host.name}: host={len(other)}, plugin={len(plugin)}, overlap=0')


def cpp_sources(pages, entry, names):
    package, cls = entry.rsplit('.', 1)
    template = (ROOT / 'tools/PanelPage.java.in').read_text(encoding='utf-8')
    source = pages / (cls + '.java')
    source.write_text(template.replace('@PACKAGE@',package).replace('@CLASS@',cls), encoding='utf-8')
    ui = pages / 'dev/rnaml/ui'
    ui.mkdir(parents=True)
    for path in (ROOT / 'tools/cpp').glob('*.java'):
        shutil.copyfile(path, ui/path.name)
    for name in ('JavaBridge.java', 'CppRenderer.java'):
        if not (ui/name).is_file():
            raise ValueError('缺少 C++ 桥源码：tools/cpp/'+name)
    # 原包根用冒号分隔，运行时再恢复，避免常量池改写把映射两端都变成别名。
    roots = ', '.join('"'+k.replace('.', ':')+'"' for k in names)
    aliases = ', '.join('"'+v+'"' for v in names.values())
    (ui/'Relocations.java').write_text(f'''package dev.rnaml.ui;

public final class Relocations {{
    private static final String[] ROOTS = {{{roots}}};
    private static final String[] ALIASES = {{{aliases}}};
    static {{
        for (int i = 0; i < ROOTS.length; i++) ROOTS[i] = ROOTS[i].replace(':', '.');
    }}

    public static String map(String original) {{
        if (original == null) return null;
        String dotted = original.replace('/', '.');
        for (int i = 0; i < ROOTS.length; i++) {{
            String root = ROOTS[i];
            int end = root.length();
            if (dotted.startsWith(root) && (dotted.length() == end || dotted.charAt(end) == '.'))
                return ALIASES[i] + original.substring(end);
        }}
        return original;
    }}
}}
''', encoding='utf-8')


def build(pages, entry, output, res=None, host=None, cpp=False, dependency=(), relocate=()):
    if cpp and pages is not None:
        raise ValueError('--cpp 模式无需传页面目录')
    if not cpp and (dependency or relocate):
        raise ValueError('--dependency 和 --relocate 仅用于 --cpp 模式')
    if not cpp and pages is None:
        raise ValueError('需要页面目录或 --cpp')
    names = mapping(entry, relocate)
    deps = dependencies(dependency)
    slash, dot = renamer(names,'/'), renamer(names,'.')
    project = ROOT / 'material'
    build_dir = project / 'build'
    tools = sdk() / 'build-tools/35.0.0'
    gradle = os.environ.get('GRADLE_BIN') or shutil.which('gradle')
    if not gradle: raise SystemExit('请将 Gradle 8.8 加入 PATH 或设置 GRADLE_BIN')
    with TemporaryDirectory() as work:
        args = ['-PrnPackage='+names['dev.rnaml.material']+'.resources']
        if cpp:
            pages = Path(work)/'pages'
            pages.mkdir()
            cpp_sources(pages, entry, names)
        if deps:
            config = Path(work)/'dependencies.json'
            config.write_text(json.dumps(deps), encoding='utf-8')
            args.append('-PrnDependencies='+str(config))
        args.append('-PrnPages='+str(pages.resolve()))
        if res: args.append('-PrnRes='+str(res.resolve()))
        aapt = tools / ('aapt2.exe' if os.name=='nt' else 'aapt2')
        run(gradle,'-p',project,'assembleRelease','uiClasses','runtimeInventory', *args,
            '-Pandroid.aapt2FromMavenOverride='+str(aapt),'--no-daemon','--console=plain','--quiet')
    raw = build_dir / 'outputs/apk/release/RnUiMaterial-release-unsigned.apk'
    output.parent.mkdir(parents=True,exist_ok=True)
    with TemporaryDirectory(dir=output.parent) as tmp:
        tmp = Path(tmp)
        jar = tmp / 'private.jar'
        with ZipFile(jar,'w') as z:
            for f in (build_dir/'classpath.txt').read_text(encoding='utf-8').splitlines():
                for name,data in classes(Path(f)):
                    new = slash(name.encode()).decode()
                    if new in z.NameToInfo: raise ValueError('重复定义 '+new)
                    z.writestr(new,rewrite_class(data,slash,dot))
        run('java','-Xmx3g','-cp',tools/'lib/d8.jar','com.android.tools.r8.D8','--release',
            '--min-api',21,'--lib',sdk()/'platforms/android-35/android.jar','--output',tmp,jar)
        with ZipFile(raw) as src, ZipFile(tmp/'ui.apk','w',ZIP_DEFLATED) as dest:
            for n in src.namelist():
                if re.fullmatch(r'classes[0-9]*\.dex',n): continue
                check_content(n, raw)
                if n == METADATA:
                    raise ValueError('依赖占用了组件包元数据路径：'+n)
                data = src.read(n)
                if n.endswith(('.xml','.arsc')): data = resource_names(data,names)
                if n.startswith('META-INF/services/'):
                    service = n[len('META-INF/services/'):]
                    n, data = 'META-INF/services/' + dot(service.encode()).decode(), dot(data)
                if not n.startswith(('META-INF/', 'res/', 'assets/')):
                    n = slash(n.encode()).decode()
                dest.writestr(n,data,ZIP_STORED if n=='resources.arsc' else ZIP_DEFLATED)
            dest.writestr(METADATA, json.dumps(metadata(entry, cpp, names)))
            for dex in sorted(tmp.glob('classes*.dex')): dest.write(dex,dex.name)
        aligned = tmp/'aligned.apk'
        run(tools/('zipalign.exe' if os.name=='nt' else 'zipalign'), '4', tmp/'ui.apk', aligned)
        verify(aligned, entry, cpp)
        if host: compare_host(aligned, host)
        aligned.replace(output)
    inventory = (build_dir/'runtime.txt').read_text(encoding='utf-8')
    output.with_suffix('.dependencies.txt').write_text(inventory+'\n'+'\n'.join(f'{k} -> {v}' for k,v in names.items())+'\n',encoding='utf-8')


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--cpp',action='store_true',help='使用 SDK 内置的 C++ 面板页面，省略 pages')
    parser.add_argument('--dependency', action='append', default=[], help='--cpp 依赖：Maven 坐标或本地 JAR/AAR，可重复')
    parser.add_argument('--relocate', action='append', default=[], help='--cpp 额外重定位包根，可重复')
    parser.add_argument('pages',type=Path,nargs='?')
    parser.add_argument('entry')
    parser.add_argument('output',type=Path)
    parser.add_argument('--res',type=Path)
    parser.add_argument('--host',type=Path,help='对比目标宿主 APK 的全部 DEX 类定义')
    build(**vars(parser.parse_args()))
