#!/bin/sh
# Motor Zax: the adaptive scaling (zax_upscale_gl.cpp) on a Linux PC with Mesa (its software GL ES 3.2, no GPU needed):
# a picture drawn small (the truth's area average), scaled back up by it and by a plain bilinear blend, both measured
# against the truth (PSNR; numpy and scikit-image).
#   sh tests/run_zax_upscale_test.sh [scale 2] [sharpness 0.8]
set -e
here=$(cd "$(dirname "$0")" && pwd)
src=$(dirname "$here")
work=${ZAX_TEST_DIR:-/tmp/zax_upscale_test}
mkdir -p "$work"
inc=${ZAX_GL_HEADERS:-/usr/include}
lib=/usr/lib/x86_64-linux-gnu
c++ -std=c++17 -O2 -I"$inc" -I"$src" -o "$work/zax_upscale_test" "$here/zax_upscale_test.cpp" "$src/zax_upscale_gl.cpp" \
    "$lib/libEGL.so.1" "$lib/libGLESv2.so.2"
python3 - "$work" "${1:-2}" "${2:-0.8}" <<'PY'
import subprocess, sys, numpy as np
from skimage import data, transform, metrics, io
work, k, sharp = sys.argv[1], int(sys.argv[2]), sys.argv[3]
def ppm(p, a):
    a = np.clip(a * 255 + 0.5, 0, 255).astype(np.uint8)
    with open(p, 'wb') as f: f.write(b'P6\n%d %d\n255\n' % (a.shape[1], a.shape[0])); f.write(a.tobytes())
def read(p): return io.imread(p).astype(np.float64) / 255
rows = []
for name in ('astronaut', 'coffee', 'chelsea'):
    t = getattr(data, name)()[..., :3].astype(np.float64) / 255
    h, w = (t.shape[0] // (k * 4)) * k * 4, (t.shape[1] // (k * 4)) * k * 4
    t = t[:h, :w]
    small = t.reshape(h // k, k, w // k, k, 3).mean(axis=(1, 3))
    ppm(f'{work}/{name}_small.ppm', small)
    out = subprocess.run([f'{work}/zax_upscale_test', f'{work}/{name}_small.ppm', str(w), str(h), sharp,
                          f'{work}/{name}_easu.ppm', f'{work}/{name}_both.ppm'], capture_output=True, text=True,
                         env={'EGL_PLATFORM': 'surfaceless'})
    if out.returncode: print(out.stdout, out.stderr); sys.exit(1)
    lin = transform.resize(small, (h, w), order=1, mode='edge', anti_aliasing=False)
    easu, both = read(f'{work}/{name}_easu.ppm'), read(f'{work}/{name}_both.ppm')
    ref = np.clip(t * 255 + 0.5, 0, 255).astype(np.uint8).astype(np.float64) / 255
    p = lambda a: metrics.peak_signal_noise_ratio(ref, a, data_range=1)
    g = lambda a: np.abs(np.diff(a.mean(axis=2), axis=1)).mean() * 1000
    rows.append((name, p(lin), p(easu), p(both), g(ref), g(lin), g(both), out.stdout.strip()))
print(f'x{k}, sharpness {sharp}:  PSNR bilinear / adaptive (EASU) / adaptive + RCAS   ·   edge energy truth / bilinear / adaptive')
for r in rows:
    print(f'  {r[0]:10s} {r[1]:6.2f} / {r[2]:6.2f} / {r[3]:6.2f} dB   ·   {r[4]:5.1f} / {r[5]:5.1f} / {r[6]:5.1f}   ({r[7]})')
PY
