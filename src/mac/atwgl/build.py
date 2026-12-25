#!/usr/bin/env python3
"""build.py ENTRIES OUT: our OpenGL on Metal as a library. ENTRIES is the list of functions from src/mac/metal189/generate.py. What the sources do not answer gets a stand-in that says its name once."""
import re, subprocess, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
names = re.findall(r'ENTRY\(\d+, (\w+),', Path(sys.argv[1]).read_text())
out = Path(sys.argv[2]).resolve(); out.mkdir(parents=True, exist_ok=True)
have = set(re.findall(r'^API [^;{]*?\b(\w+)\(', (HERE / 'gl.mm').read_text(encoding='utf-8'), re.M))
missing = [n for n in names if n not in have]
(out / 'stubs.cpp').write_text('#include <string>\nnamespace atw { void doubt(const std::string&); }\n' + ''.join(
    f'extern "C" __attribute__((visibility("default"))) long {n}() {{ atw::doubt("missing: {n}"); return 0; }}\n' for n in missing))
JDK = Path(__import__('os').environ.get('JAVA_HOME') or '/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home')
flags = ['clang++', f'-I{JDK}/include', f'-I{JDK}/include/darwin', '-std=c++20', '-O2', '-fobjc-arc', '-fvisibility=hidden', '-Wno-deprecated-declarations', '-Wno-dangling-else', '-Wno-parentheses', '-Wno-logical-op-parentheses', '-mmacosx-version-min=13.0', '-c']
jobs = [(subprocess.Popen([*flags, str(f), '-o', str(out / (f.stem + '.o'))], stderr=subprocess.PIPE, text=True), f) for f in (HERE / 'gl.mm', HERE / 'frame.mm', HERE / 'glsl.cpp', HERE / 'window.mm', out / 'stubs.cpp')]
bad = False
for job, f in jobs:
    errors = job.communicate()[1]
    if job.returncode: bad = True; print(f.name, *[l for l in errors.splitlines() if 'error:' in l][:14], sep='\n')
if bad: sys.exit(1)
# A name of its own: without it the library carries the path of the folder it was made in.
subprocess.run(['clang++', '-dynamiclib', '-install_name', '@rpath/libatwgl.dylib', *[str(out / f'{n}.o') for n in ('gl', 'frame', 'glsl', 'window', 'stubs')], '-framework', 'Metal', '-framework', 'Foundation', '-framework', 'QuartzCore', '-framework', 'AppKit', '-lcompression', '-o', str(out / 'libatwgl.dylib')], check=True)
subprocess.run(['codesign', '--force', '--sign', '-', str(out / 'libatwgl.dylib')], check=True, capture_output=True)
classes = out / 'classes'
subprocess.run([str(JDK / 'bin/javac'), '-nowarn', '-source', '17', '-target', '17', '--add-exports', 'java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED', '-d', str(classes), str(HERE / 'Gl.java')], check=True, stderr=subprocess.DEVNULL)
(out / 'manifest').write_text('Premain-Class: com.atw.metal.Gl\n')
subprocess.run([str(JDK / 'bin/jar'), 'cfm', str(out / 'atwgl.jar'), str(out / 'manifest'), '-C', str(classes), '.'], check=True)
print(f'built, {len(names) - len(missing)} functions answered, {len(missing)} with a stand-in')
