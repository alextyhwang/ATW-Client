"""Emit the recording and replay entry points from the pinned Khronos registry in metalgldrv."""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def prototypes(xml):
    root = ET.parse(xml).getroot()
    core = {c.get('name') for f in root.findall('feature') if f.get('api') == 'gl' and f.get('number') <= '2.1'
            for c in f.findall('require/command')}
    extra = {'glMapBufferRange', 'glCopyBufferSubData', 'glGenerateMipmap', 'glDrawBuffers',
             'glDrawArraysInstanced', 'glDrawElementsInstanced', 'glVertexAttribDivisor', 'glBindVertexArray',
             'glGenVertexArrays', 'glDeleteVertexArrays', 'glGetStringi', 'glBindFragDataLocation',
             'glBlitFramebuffer', 'glRenderbufferStorage', 'glRenderbufferStorageMultisample', 'glBlendEquationSeparate',
             'glFramebufferTexture1D', 'glFramebufferTexture2D', 'glFramebufferTexture3D', 'glFramebufferTextureLayer',
             'glFramebufferTexture', 'glGetHandle', 'glGetInfoLog', 'glGetAttachedObjects', 'glGetObjectParameteriv',
             'glGetObjectParameterfv', 'glGetFramebufferAttachmentParameteriv'}
    result = {}
    for fn in root.findall('commands/command'):
        name = fn.findtext('proto/name')
        base = re.sub('(ARB|EXT|APPLE)$', '', name)
        if not (base in core | extra or re.fullmatch(
                r'gl(Gen|Bind|Delete|Is|Check|Get|Framebuffer|Renderbuffer|Draw|Test|Finish|Set|Flush|Begin|End|Query)'
                r'\w*(Framebuffer|Renderbuffer|Fence|Object|Program|Buffer|Query)\w*', base) or
                re.fullmatch(r'gl(Create|Attach|Use|Delete|Detach|Get)\w*Object\w*ARB', name)):
            continue
        ret = ''.join(fn.find('proto').itertext())[:-len(name)].strip()
        types = []
        for param in fn.findall('param'):
            t = ''.join(param.itertext())
            types.append(t[:t.rfind(param.findtext('name'))].strip())
        result[name] = ret, types
    return result


def generate(xml, out):
    names = prototypes(xml)
    # Only declarations included in the driver's generated desktop API.
    header = (out / 'glapi.h').read_text()
    known = set(re.findall(r'APIENTRY (gl\w+)\(', header))
    rows, calls, decode = [], [], []
    for name in sorted(set(names) & known):
        ret, types = names[name]
        idx = len(rows) + 1
        args = [f'a{i}' for i in range(len(types))]
        params = ', '.join(f'{t} {a}' for t, a in zip(types, args))
        mask = sum(1 << i for i, t in enumerate(types) if '*' in t)
        rows.append(f'ENTRY({idx}, {name}, {len(types)}, {mask})')
        suffix = ', ' + ', '.join(args) if args else ''
        result = '' if ret == 'void' else 'auto returned = '
        calls.append(f'static {ret} wrap_{name}({params}) {{\n'
                     f'    Call call({idx}{suffix});\n'
                     f'    {result}reinterpret_cast<decltype(&{name})>(original[{idx}])({", ".join(args)});\n'
                     + ('    call.finish();\n' if not result else '    call.finish(bits(returned));\n    return returned;\n') + '}')
        typed = ', '.join(f'unpack<{t}>(a[{i}])' for i, t in enumerate(types))
        run = f'reinterpret_cast<decltype(&{name})>(procs[{idx}])({typed})'
        decode.append(f'case {idx}: ' + (run + '; return 0;' if not result else f'return bits({run});'))
    for file, lines in [('entries.inc', rows), ('wrap.inc', calls), ('replay.inc', decode)]:
        (out / file).write_text('\n'.join(lines) + '\n')


if __name__ == '__main__':
    generate(Path(sys.argv[1]), Path(sys.argv[2]))
