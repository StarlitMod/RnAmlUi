import json
import shutil
import struct
import subprocess
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch
from zipfile import ZipFile

import material
from embed import embed
from material import mapping, renamer, resource_names


class RelocationTest(unittest.TestCase):
    names = mapping('com.example.mykotlin.Settings')

    def test_business_names(self):
        for value in (b'com.example.mykotlin.Settings', b'com.example.androidx.Home',
                      b'https://androidx.example.org/help', b'com/example/androidx/Home.class'):
            for sep in ('.', '/'):
                self.assertEqual(renamer(self.names, sep)(value), value)

    def test_descriptors(self):
        name = self.names['androidx'].encode()
        self.assertEqual(renamer(self.names, '/')(b'(ILandroidx/core/A;)[Landroidx/core/B;'),
                         b'(IL'+name+b'/core/A;)[L'+name+b'/core/B;')

    def test_string_pool(self):
        for utf8 in (True, False):
            for text in ('androidx.core.View', 'com.example.androidx.View'):
                def xml(s):
                    raw = (bytes([len(s)]*2)+s.encode()+b'\0' if utf8 else
                           struct.pack('<H',len(s))+s.encode('utf-16le')+b'\0\0')
                    size = 32+len(raw)
                    return struct.pack('<HHIHH7I',3,8,8+size,1,28,size,1,0,256 if utf8 else 0,32,0,0)+raw
                expected = self.names['androidx']+'.core.View' if text.startswith('androidx.') else text
                self.assertEqual(resource_names(xml(text), self.names), xml(expected))


class PluginTest(unittest.TestCase):
    entry = 'com.example.panel.Settings'
    gson = 'com.google.gson'
    names = mapping(entry, [gson, 'com.google'])

    def setUp(self):
        work = TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.tmp = Path(work.name)

    def test_extra_roots(self):
        long_root = 'com.example.very.long.package.name.for.a.library'
        self.assertEqual(len(mapping(self.entry, [long_root])[long_root]), len(long_root))
        self.assertEqual(renamer(self.names, '/')(b'Lcom/google/gson/Gson;'),
                         ('L'+self.names[self.gson]+'/Gson;').encode())
        for invalid in ('com.example', 'com..bad', 'java.lang', 'android'):
            with self.assertRaises(ValueError):
                mapping(self.entry, [invalid])

    def test_dependencies(self):
        deps = ['com.google.code.gson:gson:2.10.1']
        for ext in ('.jar', '.aar'):
            dep = self.tmp/('local lib'+ext)
            with ZipFile(dep, 'w') as archive:
                archive.writestr('NOTICE', 'test')
            deps.append(str(dep.resolve()))
        self.assertEqual(material.dependencies(deps), deps)
        with ZipFile(dep, 'a') as archive:
            archive.writestr('jni/arm64-v8a/libextra.so', b'')
        with self.assertRaisesRegex(ValueError, 'libextra.so'):
            material.dependencies(deps)
        for invalid in ('group:artifact', 'missing.jar', 'libextra.so'):
            with self.assertRaises(ValueError):
                material.dependencies([invalid])

    @unittest.skipUnless(shutil.which('javac') and shutil.which('java'), '需要 JDK')
    def test_cpp_runtime_mapping_after_rewrite(self):
        tools = self.tmp/'tools'
        (tools/'cpp').mkdir(parents=True)
        (tools/'PanelPage.java.in').write_text('package @PACKAGE@; public class @CLASS@ {}')
        for cls in ('JavaBridge', 'CppRenderer', 'Helper'):
            (tools/'cpp'/(cls+'.java')).write_text('package dev.rnaml.ui; public class '+cls+' {}')
        pages = self.tmp/'pages'
        pages.mkdir()
        with patch.object(material, 'ROOT', self.tmp):
            material.cpp_sources(pages, self.entry, self.names)
        self.assertTrue((pages/'dev/rnaml/ui/Helper.java').is_file())
        # 真实编译并重写常量池，命令行传入原名，防止测试输入也被改写。
        probe = pages/'Probe.java'
        probe.write_text('public class Probe { public static void main(String[] args) {'
                         'for (String s : args) System.out.println(dev.rnaml.ui.Relocations.map(s)); }}')
        classes = self.tmp/'classes'
        classes.mkdir()
        subprocess.run(['javac', '-d', classes, *pages.rglob('*.java')], check=True, cwd=self.tmp)
        slash, dot = renamer(self.names, '/'), renamer(self.names, '.')
        for name, data in material.classes(classes):
            target = self.tmp/slash(name.encode()).decode()
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(material.rewrite_class(data, slash, dot))
        self.assertTrue((self.tmp/'com/example/panel/Settings.class').is_file())
        inputs = ['com.google.gson.Gson', 'com/google/gson/Gson', 'com.google.gsonx.Foo',
                  'dev.rnaml.ui.Ui', 'androidx.core.View', self.entry, 'java.lang.String']
        result = subprocess.check_output(['java', '-cp', self.tmp, 'Probe', *inputs], text=True, cwd=self.tmp)
        self.assertEqual(result.splitlines(), [dot(slash(s.encode())).decode() for s in inputs])

    def test_verify_and_embed_modes(self):
        apk, header = self.tmp/'panel.apk', self.tmp/'Ui.h'
        ui = self.names['dev.rnaml.ui']
        def write(info):
            with ZipFile(apk, 'w') as z:
                z.writestr('classes.dex', bytes(112))
                z.writestr('resources.arsc', b'')
                if info is not None:
                    z.writestr(material.METADATA, json.dumps(info))
        def descriptor(name):
            return ('L'+name.replace('.', '/')+';').encode()
        found = {descriptor(self.entry), descriptor(ui+'.Ui'),
                 descriptor(self.names['com.google.android.material']+'.button.MaterialButton')}
        with patch.object(material, 'types', return_value=([], found)):
            write(None)
            embed(apk, None, self.entry, header)
            self.assertIn(self.entry, header.read_text())
            write(material.metadata(self.entry, False, mapping(self.entry)))
            with self.assertRaisesRegex(ValueError, '--cpp'):
                embed(apk, None, self.entry, header, True)
            info = material.metadata(self.entry, True, self.names.copy())
            write(info)
            with self.assertRaisesRegex(ValueError, '--cpp'):
                embed(apk, None, self.entry, header)
            for cls in ('JavaBridge', 'CppRenderer', 'Relocations'):
                with self.assertRaisesRegex(ValueError, cls):
                    material.verify(apk, self.entry)
                found.add(descriptor(ui+'.'+cls))
            found.add(descriptor(self.names[self.gson]+'.Gson'))
            embed(apk, None, self.entry, header, True)
            info['relocations'][self.gson] = 'invalid'
            write(info)
            with self.assertRaisesRegex(ValueError, '重定位'):
                material.verify(apk, self.entry)


if __name__ == '__main__':
    unittest.main()
