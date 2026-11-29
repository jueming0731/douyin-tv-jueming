#!/usr/bin/env python3
"""Smali-to-helper linkage check (offline; javac + javap only, no device, no APK install).

The restored native tree (work/carplay-tv-patch) calls our helper DEX from patched smali. A renamed,
removed, non-public or non-static target compiles fine and only fails on the television with
NoSuchMethodError / IllegalAccessError. This check:

1. compiles every src/org/tv/douyin/patch/*.java (javac --release 8 against android-34);
2. scans every smali*/**/*.smali for references to Lorg/tv/douyin/patch/... and requires, via
   javap -s -p, that each referenced class is public and each method/field exists with the exact
   descriptor, is public, and is static exactly when the instruction is static (invoke-static,
   sget/sput);
3. checks the helper's own reflective string targets (Class.forName("org.tv.douyin.patch.X"),
   .getMethod("m", T.class...) on such a class, and getMethods() name lookups), because those also
   only fail at run time.
"""
from pathlib import Path
import os
import re
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parent
ROOT = PROJECT.parents[1]
SRC = PROJECT / 'src/org/tv/douyin/patch'
NATIVE = ROOT / 'work/carplay-tv-patch'
PACKAGE = 'org/tv/douyin/patch/'


def tool_home():
    for key in ('TV_JAVA_HOME', 'JAVA_HOME'):
        value = os.environ.get(key)
        if value and (Path(value) / 'bin/javac').exists():
            return Path(value)
    return ROOT / 'work/toolchains/jdk-17.0.21+9/Contents/Home'


def android_jar():
    for key in ('TV_ANDROID_JAR', 'ANDROID_JAR'):
        value = os.environ.get(key)
        if value and Path(value).is_file():
            return Path(value)
    return ROOT / 'work/android-sdk/platforms/android-34/android.jar'


JAVA = tool_home() / 'bin'
ANDROID = android_jar()

INVOKE = re.compile(r'^\s*invoke-(static|virtual|direct|interface|super)(?:/range)?\s+\{[^}]*\},\s*L(org/tv/douyin/patch/[\w$]+);->([\w$<>]+)(\([^)]*\)\S+)', re.M)
FIELD = re.compile(r'^\s*([si])(?:get|put)(?:-[\w-]+)?\s+[^,]+,(?:\s*[^,]+,)?\s*L(org/tv/douyin/patch/[\w$]+);->([\w$]+):(\S+)', re.M)
MENTION = re.compile(r'L(org/tv/douyin/patch/[\w$]+);')

PRIMITIVE = {'boolean': 'Z', 'byte': 'B', 'char': 'C', 'short': 'S', 'int': 'I', 'long': 'J', 'float': 'F', 'double': 'D', 'void': 'V'}
JAVA_LANG = {'Object', 'String', 'CharSequence', 'Integer', 'Long', 'Boolean', 'Float', 'Double', 'Number', 'Class', 'Runnable', 'Throwable'}


def run(args):
    p = subprocess.run([str(a) for a in args], cwd=ROOT, capture_output=True, text=True)
    if p.returncode:
        raise SystemExit('command failed: ' + ' '.join(map(str, args)) + '\n' + p.stdout + p.stderr)
    return p.stdout


class Members:
    """javap -s -p view of one class: {(name, descriptor): (public, static)} for methods and fields."""

    def __init__(self, text):
        self.public_class = False
        self.found = False
        self.members = {}
        lines = text.splitlines()
        for i, line in enumerate(lines):
            if not self.found and re.search(r'\b(class|interface|enum)\b', line) and line.rstrip().endswith('{'):
                self.found = True
                self.public_class = line.lstrip().startswith('public ')
                continue
            if i + 1 < len(lines) and lines[i + 1].strip().startswith('descriptor:'):
                decl = line.strip().rstrip(';')
                descriptor = lines[i + 1].split('descriptor:', 1)[1].strip()
                head = decl.split('(', 1)[0]
                name = head.split()[-1] if head.split() else ''
                if '.' in name:  # constructor: fully qualified class name
                    name = '<init>'
                words = head.split()
                self.members[(name, descriptor)] = ('public' in words, 'static' in words)


def javap(classes, internal, cache):
    if internal not in cache:
        p = subprocess.run([str(JAVA / 'javap'), '-s', '-p', '-cp', str(classes), internal.replace('/', '.')], cwd=ROOT, capture_output=True, text=True)
        cache[internal] = Members(p.stdout if p.returncode == 0 else '')
    return cache[internal]


def java_descriptor(type_name, imports):
    array = ''
    while type_name.endswith('[]'):
        array += '['
        type_name = type_name[:-2]
    if type_name in PRIMITIVE:
        return array + PRIMITIVE[type_name]
    if '.' in type_name:
        return array + 'L' + type_name.replace('.', '/') + ';'
    if type_name in imports:
        return array + 'L' + imports[type_name].replace('.', '/') + ';'
    if type_name in JAVA_LANG:
        return array + 'Ljava/lang/' + type_name + ';'
    return array + 'L' + PACKAGE + type_name + ';'


def method_call(text, index):
    """('name', [arg sources]) for text[index:] starting with '.getMethod(', or None."""
    m = re.match(r'\.getMethod\(\s*"([\w$]+)"', text[index:])
    if not m:
        return None
    depth, i, start, args = 1, index + len('.getMethod('), None, []
    i = index + m.end()
    current = ''
    while i < len(text) and depth:
        c = text[i]
        if c == '(':
            depth += 1
        elif c == ')':
            depth -= 1
            if depth == 0:
                break
        if c == ',' and depth == 1:
            if current.strip():
                args.append(current.strip())
            current = ''
        elif depth >= 1:
            current += c
        i += 1
    if current.strip():
        args.append(current.strip())
    return m.group(1), args


def argument_descriptor(source, imports, locals_):
    if source.endswith('.class'):
        return java_descriptor(source[:-len('.class')].strip(), imports)
    if source in locals_:
        return 'L' + PACKAGE + locals_[source] + ';'
    return None   # an expression: any single parameter


def parameters(descriptor):
    body, out, i = descriptor[1:descriptor.index(')')], [], 0
    while i < len(body):
        j = i
        while body[j] == '[':
            j += 1
        if body[j] == 'L':
            j = body.index(';', j)
        out.append(body[i:j + 1])
        i = j + 1
    return out


def matches(actual, wanted):
    return len(actual) == len(wanted) and all(w is None or w == a for a, w in zip(actual, wanted))


def main():
    for required in (JAVA / 'javac', JAVA / 'javap', ANDROID, NATIVE):
        if not Path(required).exists():
            raise SystemExit('missing toolchain or restored tree: ' + str(required))
    problems = []
    with tempfile.TemporaryDirectory(prefix='hook-signatures-') as temp:
        classes = Path(temp) / 'classes'
        classes.mkdir()
        run([JAVA / 'javac', '-encoding', 'UTF-8', '--release', '8', '-Xlint:-options', '-nowarn', '-cp', ANDROID, '-d', classes, *sorted(SRC.glob('*.java'))])
        cache = {}

        # ---- smali -> helper
        sites, files = set(), set()
        for smali in sorted(NATIVE.glob('smali*/**/*.smali')):
            text = smali.read_text(errors='ignore')
            if PACKAGE not in text:
                continue
            relative = str(smali.relative_to(NATIVE))
            covered = set()
            for kind, owner, name, descriptor in INVOKE.findall(text):
                sites.add(('method', owner, name, descriptor, kind == 'static', relative))
                covered.add(owner)
            for kind, owner, name, descriptor in FIELD.findall(text):
                sites.add(('field', owner, name, descriptor, kind == 's', relative))
                covered.add(owner)
            for owner in set(MENTION.findall(text)):
                sites.add(('class', owner, '', '', False, relative))
            files.add(relative)
        signatures = set()
        for what, owner, name, descriptor, static, relative in sorted(sites):
            members = javap(classes, owner, cache)
            label = owner.split('/')[-1] + ('' if what == 'class' else '.' + name + (descriptor if what == 'method' else ':' + descriptor))
            if not members.found:
                problems.append('missing class %s (%s)' % (owner, relative))
                continue
            if not members.public_class:
                problems.append('class %s is not public (%s)' % (owner, relative))
                continue
            if what == 'class':
                continue
            signatures.add((owner, name, descriptor))
            flags = members.members.get((name, descriptor))
            if flags is None:
                problems.append('missing %s %s (%s)' % (what, label, relative))
            elif not flags[0]:
                problems.append('not public: %s (%s)' % (label, relative))
            elif flags[1] != static:
                problems.append('static mismatch (smali %s): %s (%s)' % ('static' if static else 'instance', label, relative))
        call_sites = {(o, n, d, f) for w, o, n, d, s, f in sites if w != 'class'}

        # ---- helper reflective string targets
        reflective = 0
        for source in sorted(SRC.glob('*.java')):
            text = source.read_text(encoding='utf-8')
            imports = {m.group(1).rsplit('.', 1)[-1]: m.group(1) for m in re.finditer(r'^import\s+([\w.]+);', text, re.M)}
            targets = []
            for m in re.finditer(r'Class\.forName\("org\.tv\.douyin\.patch\.([\w$]+)"\)', text):
                targets.append((m.group(1), None, None))
                after = text[m.end():]
                if after.startswith('.getMethod('):
                    call = method_call(after, 0)
                    if call:
                        targets.append((m.group(1),) + call)
            # Locals holding such a class, scoped to the rest of the enclosing method.
            for m in re.finditer(r'(\w+)\s*=\s*Class\.forName\("org\.tv\.douyin\.patch\.([\w$]+)"\)', text):
                var, owner = m.group(1), m.group(2)
                scope = text[m.end():]
                close = re.search(r'\n    \}\s*\n', scope)
                scope = scope[:close.start()] if close else scope
                for g in re.finditer(r'\b' + re.escape(var) + r'\.getMethod\(', scope):
                    call = method_call(scope, g.end() - len('.getMethod('))
                    if call:
                        targets.append((owner,) + call)
                for g in re.finditer(r'\b' + re.escape(var) + r'\.getMethods\(\)\)\s*if\s*\(\s*\w+\.getName\(\)\.equals\("([\w$]+)"\)', scope):
                    targets.append((owner, g.group(1), 'any'))
            locals_ = {m.group(1): m.group(2) for m in re.finditer(r'(\w+)\s*=\s*Class\.forName\("org\.tv\.douyin\.patch\.([\w$]+)"\)', text)}
            for owner, name, args in targets:
                reflective += 1
                members = javap(classes, PACKAGE + owner, cache)
                where = source.name
                if not members.found:
                    problems.append('reflective Class.forName target missing: %s (%s)' % (owner, where))
                    continue
                if name is None:
                    continue
                methods = [((n, d), flags) for (n, d), flags in members.members.items() if n == name and d.startswith('(')]
                if args != 'any':
                    wanted = [argument_descriptor(a, imports, locals_) for a in args]
                    methods = [entry for entry in methods if matches(parameters(entry[0][1]), wanted)]
                if not methods:
                    problems.append('reflective method target missing: %s.%s %s (%s)' % (owner, name, '' if args == 'any' else '(' + ', '.join(args) + ')', where))
                elif not any(flags[0] for _, flags in methods):
                    problems.append('reflective method target not public: %s.%s (%s)' % (owner, name, where))

    for problem in problems:
        print('FAIL', problem)
    if problems:
        raise SystemExit('Hook linkage: %d problem(s)' % len(problems))
    if not signatures:
        raise SystemExit('Hook linkage: no smali references found; is work/carplay-tv-patch restored?')
    print('Hook linkage: %d unique smali targets, %d (target, file) call sites in %d smali files, %d reflective helper targets; '
          'all public with exact descriptors (javac/javap only; no device or APK)' % (len(signatures), len(call_sites), len(files), reflective))


if __name__ == '__main__':
    main()
