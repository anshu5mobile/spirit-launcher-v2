#!/usr/bin/env python3
"""Reports ELF LOAD-segment alignment (16 KB page-size check) for .so files inside an AAB/APK/AAR/zip or a folder,
including .so files inside .tar.xz / .zip archives nested in assets (the bundled Java runtime).
64-bit ABIs (arm64-v8a, x86_64) must have p_align >= 16384 for Android 15+ 16 KB devices.
Usage: verify_native_alignment.py <path> [...]   exit 1 when a 64-bit library fails."""
import io, os, struct, sys, tarfile, zipfile

def aligns(d):
    if d[:4] != b'\x7fELF': return None
    is64 = d[4] == 2
    if is64:
        phoff, = struct.unpack_from('<Q', d, 0x20); es, n = struct.unpack_from('<HH', d, 0x36)
    else:
        phoff, = struct.unpack_from('<I', d, 0x1c); es, n = struct.unpack_from('<HH', d, 0x2a)
    r = set()
    for i in range(n):
        o = phoff + i * es
        if struct.unpack_from('<I', d, o)[0] == 1:
            r.add(struct.unpack_from('<Q', d, o + 48)[0] if is64 else struct.unpack_from('<I', d, o + 28)[0])
    return is64, sorted(r)

results = []
def check(name, data):
    a = aligns(data)
    if a is None: return
    is64, al = a
    ok = all(x >= 16384 for x in al)
    results.append((name, is64, al, ok))

def scan_bytes(name, data):
    low = name.lower()
    if low.endswith(('.tar.xz', '.txz')):
        with tarfile.open(fileobj=io.BytesIO(data), mode='r:xz') as t:
            for m in t:
                if m.isfile() and m.size > 4:
                    scan_bytes(name + '!' + m.name, t.extractfile(m).read())
    elif low.endswith(('.zip', '.aar', '.apk', '.aab', '.jar')) and not low.endswith('.jar'):
        scan_zip(name, zipfile.ZipFile(io.BytesIO(data)))
    elif low.endswith('.so') or '.so.' in low or '/bin/' in low or data[:4] == b'\x7fELF':
        check(name, data)

def scan_zip(prefix, z):
    for n in z.namelist():
        if n.endswith('/'): continue
        if n.endswith(('.so', '.tar.xz', '.zip', '.aar', '.apk')) or '/lib/' in n or '/jniLibs/' in n:
            scan_bytes(prefix + ':' + n, z.read(n))

for p in sys.argv[1:]:
    if os.path.isdir(p):
        for root, _, files in os.walk(p):
            for f in files:
                fp = os.path.join(root, f)
                if f.endswith(('.so', '.tar.xz', '.zip', '.aar')) or '.so.' in f:
                    with open(fp, 'rb') as fh: scan_bytes(fp, fh.read())
    else:
        with open(p, 'rb') as fh: scan_bytes(p, fh.read())

def arch(name):
    for a in ('arm64-v8a', 'x86_64', 'armeabi-v7a', 'x86', 'aarch64', 'amd64', 'i386', 'arm'):
        if '/' + a + '/' in name or a in name: return a
    return '?'

bad = 0
for name, is64, al, ok in sorted(results):
    tag = 'OK ' if ok else ('FAIL' if is64 else 'n/a (32-bit)')
    if is64 and not ok: bad += 1
    print(f'{tag:12} {"64" if is64 else "32"}-bit p_align={al} {name}')
print(f'\nchecked {len(results)} ELF files, 64-bit files not 16 KB aligned: {bad}')
sys.exit(1 if bad else 0)
