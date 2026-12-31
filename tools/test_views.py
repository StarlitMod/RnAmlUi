"""在桌面 JVM 验证 C++ 控件和 JNI，不需要 Android 设备。"""
import os
import platform
import shlex
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory
from material import cpp_sources

root = Path(__file__).resolve().parents[1]
tests = root / 'tools/tests'
native = root / 'native'
jdk = Path(os.environ['JAVA_HOME'])
system = {'Windows':'win32','Darwin':'darwin','Linux':'linux'}[platform.system()]
compiler = shlex.split(os.environ.get('CXX', 'c++'))

with TemporaryDirectory() as work:
    tmp = Path(work)
    def run(*cmd):
        subprocess.run(cmd, cwd=tmp, check=True)
    cpp_sources(tmp, 'example.Page', {'example.lib':'dev.rnaml.ui'})
    src = tmp/'dev/rnaml/ui'
    run(jdk/'bin/javac', '-encoding','UTF-8','-d',tmp,src/'JavaBridge.java',src/'Relocations.java',
        tests/'JavaBridgeTest.java',tests/'BridgeHost.java')
    run(jdk/'bin/java','-ea','dev.rnaml.ui.JavaBridgeTest','example.lib.JavaBridgeTest$Lib')
    (tmp/'mod').mkdir()
    (tmp/'android').mkdir()
    (tmp/'android/log.h').write_text('#include <cstdio>\n#define ANDROID_LOG_ERROR 6\n#define __android_log_print(level,tag,...) fprintf(stderr,__VA_ARGS__)\n')
    (tmp/'mod/amlmod.h').write_text('''#include <jni.h>
struct TestHost {
    JNIEnv* env;
    jobject page;
    JNIEnv* GetJNIEnvironment() { return env; }
    jobject GetAppContextObject() { return page; }
};
extern TestHost* aml;
''')
    flags = ['-std=c++17','-I.', '-I'+str(native), '-I'+str(jdk/'include'), '-I'+str(jdk/'include'/system)]
    exe = tmp/('views.exe' if system=='win32' else 'views')
    run(*compiler,*flags,native/'RnAmlView.cpp',tests/'ViewTest.cpp','-o',exe)
    run(exe)
    lib = tmp/('bridge.dll' if system=='win32' else 'bridge.so')
    run(*compiler,*flags,'-shared','-fPIC',native/'RnJava.cpp',native/'RnAmlPanel.cpp',native/'RnAmlView.cpp',
        tests/'BridgeHost.cpp','-o',lib)
    run(jdk/'bin/java','-ea','-Xcheck:jni','dev.rnaml.ui.BridgeHost',lib)
