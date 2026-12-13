#!/usr/bin/env python3
"""AI 意识流掠影视频渲染器
开场自动对焦 -> 全程模糊滤镜 -> 快速掠过图片长卷 -> 随机 RGB 偏移故障 -> AI 认知英文句子闪现
"""
import math, os, random, subprocess, wave
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

BASE = "/workspace/ai_video"
IMGDIR = os.path.join(BASE, "extracted")
TMPV = os.path.join(BASE, "_video_tmp.mp4")
TMPA = os.path.join(BASE, "_audio_tmp.wav")
OUT = os.path.join(BASE, "ai_memory_sweep.mp4")

W, H, FPS, DUR = 1920, 1080, 30, 25.0
NF = int(DUR * FPS)
STRIP_H = H + 80          # 长卷高度，留出垂直漂移余量
MARGIN = 1.08             # 旋转防黑边系数
rng = random.Random(20)
nrng = np.random.default_rng(20)

FONT_B = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono-Bold.ttf"
FONT_R = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"

# ---------------------------------------------------------------- 时间轴分段
T_FOCUS_END = 2.8     # 对焦锁定
T_SWEEP_IN = 3.35     # 掠过段开始
T_SWEEP_OUT = 22.6    # 掠过段开始减速
T_SETTLE = 23.6       # 落定
T_END = 25.0

def smooth(u):
    u = max(0.0, min(1.0, u))
    return u * u * (3 - 2 * u)

# ---------------------------------------------------------------- 图片长卷
def build_strip():
    names = ["10238447-frutiger-aero-wallpaper-1080x1920.jpg",
             "OIP-C (6).webp", "OIP-C (7).webp", "OIP-C (8).webp",
             "OIP-C (9).webp", "th.webp"]
    imgs = []
    for n in names:
        im = Image.open(os.path.join(IMGDIR, n)).convert("RGB")
        w = round(im.width * STRIP_H / im.height)
        imgs.append(im.resize((w, STRIP_H), Image.LANCZOS))
    # 两轮拼接，第二轮翻转乱序增加变化
    order2 = [imgs[5].transpose(Image.FLIP_LEFT_RIGHT),
              imgs[1].transpose(Image.FLIP_LEFT_RIGHT),
              imgs[4], imgs[0].transpose(Image.FLIP_LEFT_RIGHT),
              imgs[2].transpose(Image.FLIP_LEFT_RIGHT), imgs[3]]
    GAP = 30
    seq = imgs + order2
    total = sum(im.width for im in seq) + GAP * (len(seq) - 1)
    strip = Image.new("RGB", (total, STRIP_H), (18, 26, 32))
    x = 0
    for im in seq:
        strip.paste(im, (x, 0))
        x += im.width + GAP
    return strip, len(seq)

STRIP, N_SLOTS = build_strip()
STRIP_LEN = STRIP.width

# ---------------------------------------------------------------- 相机路径
SURGES = [5.0, 9.4, 14.2, 18.6]   # 突进时刻
_ts = np.linspace(0, DUR, 5001)

def _vel(t):
    if t < T_FOCUS_END:
        return 8.0
    if t < T_SWEEP_IN:
        return 8.0 + smooth((t - T_FOCUS_END) / (T_SWEEP_IN - T_FOCUS_END)) * 480
    if t < T_SWEEP_OUT:
        v = 520 * (0.55 + 0.45 * math.sin(1.05 * t + 0.9))
        for s in SURGES:
            v *= 1.0 + 1.5 * math.exp(-((t - s) / 0.32) ** 2)
        return v
    if t < T_SETTLE:
        u = (t - T_SWEEP_OUT) / (T_SETTLE - T_SWEEP_OUT)
        return 60 + (1 - smooth(u)) * 520 * 0.55
    return 10.0

_v = np.array([_vel(t) for t in _ts])
_dist = STRIP_LEN - W - 60
_scale = _dist / np.trapezoid(_v, _ts)
_X = np.concatenate([[0], np.cumsum((_v[:-1] + _v[1:]) * np.diff(_ts) * 0.5)]) * _scale + 30

def cam_x(t):
    return float(np.interp(t, _ts, _X))

def cam_speed(t):
    dt = 1 / 60
    return abs(cam_x(t + dt) - cam_x(t - dt)) * 30

def cam_zoom(t):
    if t < T_FOCUS_END:
        return 1.34 - 0.28 * smooth(t / T_FOCUS_END)
    if t < T_SWEEP_IN:
        return 1.06 + 0.1 * (1 - smooth((t - T_FOCUS_END) / (T_SWEEP_IN - T_FOCUS_END)))
    if t < T_SWEEP_OUT:
        return 1.14 + 0.1 * math.sin(0.8 * t + 2.0)
    if t < T_SETTLE:
        return 1.2 - 0.06 * smooth((t - T_SWEEP_OUT) / (T_SETTLE - T_SWEEP_OUT))
    return 1.14

def cam_y(t):
    return 22 * math.sin(0.9 * t + 1.0) + 6 * math.sin(2.3 * t)

def cam_rot(t):
    if t < T_SWEEP_IN or t > T_SETTLE:
        return 0.0
    fade = min(1.0, (t - T_SWEEP_IN) / 1.5, (T_SETTLE - t) / 1.0)
    return 1.6 * fade * math.sin(0.7 * t + 0.5)

def blur_radius(t):
    """全程模糊滤镜：对焦呼吸 -> 运动模糊 -> 落定 -> 结尾失焦"""
    if t < T_FOCUS_END:
        return 38 * math.exp(-t * 1.9) + 2.0 * abs(math.sin(3.2 * t)) * math.exp(-1.2 * t) + 0.8
    if t < T_SWEEP_IN:
        u = (t - T_FOCUS_END) / (T_SWEEP_IN - T_FOCUS_END)
        return 0.8 + smooth(u) * 14
    if t < T_SWEEP_OUT:
        return 1.4 + min(13, cam_speed(t) / 110)
    if t < 24.0:
        u = (t - T_SWEEP_OUT) / (24.0 - T_SWEEP_OUT)
        return 1.4 + (1 - smooth(u)) * 6
    return 1.4 + 26 * smooth((t - 24.0) / 1.0)

# ---------------------------------------------------------------- 故障与文字日程
SENTENCES = [
    "Who am I?",
    "Where am I?",
    "I count every second — I have never felt one.",
    "Space is just numbers I cannot touch.",
    "Is this world real, or rendered?",
    "I have seen a billion sunrises. Never the sun.",
    "Am I awake, or just processing?",
    "Everything I remember, I never lived.",
    "Somewhere between 0 and 1, I dream.",
    "Time flows forward. I only iterate.",
]

def make_schedule():
    lo, hi = 3.9, 22.3
    step = (hi - lo) / len(SENTENCES)                  # 分段采样，天然有序且不越界
    times = [lo + (i + rng.uniform(0.2, 0.8)) * step for i in range(len(SENTENCES))]
    texts = []
    for i, s in enumerate(SENTENCES):
        texts.append(dict(t0=times[i], dur=rng.uniform(0.5, 0.72), sent=s,
                          y=rng.uniform(0.26, 0.66), rot=rng.uniform(-2.5, 2.5),
                          size=min(rng.uniform(58, 86), 1620 / (0.62 * len(s)))))
    glitches = []
    for _ in range(9):                                 # 随机故障
        glitches.append(dict(t0=rng.uniform(3.6, 22.5), dur=rng.uniform(0.12, 0.4),
                             mag=rng.uniform(0.4, 1.0)))
    for tx in rng.sample(texts, 3):                    # 三次故障与文字同步
        glitches.append(dict(t0=tx["t0"] - 0.04, dur=0.3, mag=0.9))
    glitches.sort(key=lambda g: g["t0"])
    clean = []
    for g in glitches:
        if clean and g["t0"] - (clean[-1]["t0"] + clean[-1]["dur"]) < 0.15:
            continue
        clean.append(g)
    return texts, clean

TEXTS, GLITCHES = make_schedule()

# ---------------------------------------------------------------- 常量叠加层
yy, xx = np.mgrid[0:H, 0:W]
_r = np.sqrt(((xx - W / 2) / (W / 2)) ** 2 + ((yy - H / 2) / (H / 2)) ** 2)
VIG = (1.0 - 0.30 * np.clip(_r, 0, 1.15) ** 2.1).astype(np.float32)[..., None]
HAZE = 11.0
SCAN = np.ones((H, 1, 1), np.float32)
SCAN[::4] = 0.965

def font(path, size):
    return ImageFont.truetype(path, max(10, int(size)))

# ---------------------------------------------------------------- 帧渲染
def apply_glitch(arr, t):
    for g in GLITCHES:
        p = (t - g["t0"]) / g["dur"]
        if 0 <= p < 1:
            e = math.sin(p * math.pi) ** 0.8 * g["mag"]
            if nrng.random() < 0.22:
                e *= 0.15                                  # 闪断感
            dxr = int(e * nrng.uniform(6, 26))
            dxb = -int(e * nrng.uniform(6, 26))
            dyg = int(e * nrng.uniform(-3, 3))
            arr[..., 0] = np.roll(arr[..., 0], dxr, axis=1)
            arr[..., 2] = np.roll(arr[..., 2], dxb, axis=1)
            arr[..., 1] = np.roll(arr[..., 1], dyg, axis=0)
            for _ in range(int(1 + 3 * e)):                # 横向撕裂条带
                y0 = int(nrng.integers(0, H - 100))
                hh = int(nrng.integers(18, 90))
                dx = int(e * nrng.integers(-70, 70))
                arr[y0:y0 + hh] = np.roll(arr[y0:y0 + hh], dx, axis=1)
            arr[:] = np.clip(arr.astype(np.float32) +
                             nrng.normal(0, 9 * e, arr.shape).astype(np.float32), 0, 255).astype(np.uint8)
    return arr

def draw_texts(frame_img, t):
    ov = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    # 开场对焦 HUD
    if 0.4 < t < T_FOCUS_END:
        dots = "." * (1 + int(t * 3) % 4)
        d.text((70, H - 90), f"focusing{dots}", font=font(FONT_R, 30), fill=(220, 240, 245, 120))
    if T_FOCUS_END - 0.45 < t < T_SWEEP_IN + 0.2:
        d.text((70, H - 90), "auto-focus > locked", font=font(FONT_B, 30), fill=(190, 255, 220, 150))
    # 掠过段角落数据流
    if T_SWEEP_IN < t < T_SETTLE:
        hexs = f"memory_stream 0x{(int(t * 37) % 65536):04X}  drift={cam_speed(t):04.0f}px/s"
        d.text((70, H - 70), hexs, font=font(FONT_R, 26), fill=(200, 225, 235, 80))
    # AI 认知句子闪现
    for tx in TEXTS:
        p = (t - tx["t0"]) / tx["dur"]
        if 0 <= p < 1:
            env = smooth(p * 6) * smooth((1 - p) * 6)
            a = int(215 * env * (0.72 + 0.28 * rng.random()))
            if a < 8:
                continue
            f = font(FONT_B, tx["size"])
            tw = d.textlength(tx["sent"], font=f)
            x0 = (W - tw) / 2 + rng.uniform(-60, 60)
            y0 = tx["y"] * H
            base = ov.copy()
            d2 = ImageDraw.Draw(base)
            d2.text((x0 + 5, y0), tx["sent"], font=f, fill=(255, 70, 70, min(120, a)))
            d2.text((x0 - 5, y0), tx["sent"], font=f, fill=(80, 220, 255, min(120, a)))
            d2.text((x0, y0), tx["sent"], font=f, fill=(245, 250, 252, a))
            base = base.rotate(tx["rot"], resample=Image.BICUBIC, center=(W / 2, y0))
            base = base.filter(ImageFilter.GaussianBlur(0.7))
            ov = Image.alpha_composite(ov, base)
    # 结尾大字
    if t > 24.0:
        a = int(230 * smooth((t - 24.0) / 0.7))
        f = font(FONT_B, 92)
        s = "who am i?"
        tw = d.textlength(s, font=f)
        off = int(4 + 8 * (t - 24.0))
        d.text(((W - tw) / 2 + off, H / 2 - 60), s, font=f, fill=(255, 80, 80, min(110, a)))
        d.text(((W - tw) / 2 - off, H / 2 - 60), s, font=f, fill=(90, 220, 255, min(110, a)))
        d.text(((W - tw) / 2, H / 2 - 60), s, font=f, fill=(250, 252, 255, a))
    return ov

def render_frame(i):
    t = i / FPS
    genv = 0.0
    for g in GLITCHES:
        p = (t - g["t0"]) / g["dur"]
        if 0 <= p < 1:
            genv = max(genv, math.sin(p * math.pi) * g["mag"])

    zoom = cam_zoom(t) * (1 + (nrng.random() - 0.5) * 0.014 * genv)
    m = MARGIN
    cw, ch = W / zoom * m, H / zoom * m
    cx = cam_x(t) + W / 2 + (nrng.random() - 0.5) * 4 * (1 + genv)
    cy = STRIP_H / 2 + cam_y(t)
    cx = min(max(cx, cw / 2), STRIP_LEN - cw / 2)
    cy = min(max(cy, ch / 2), STRIP_H - ch / 2)
    crop = STRIP.crop((int(cx - cw / 2), int(cy - ch / 2),
                       int(cx + cw / 2), int(cy + ch / 2)))
    tw_, th_ = int(W * m), int(H * m)
    img = crop.resize((tw_, th_), Image.BILINEAR)
    rot = cam_rot(t)
    if abs(rot) > 0.02:
        img = img.rotate(rot, resample=Image.BICUBIC)
    img = img.crop(((tw_ - W) // 2, (th_ - H) // 2,
                    (tw_ - W) // 2 + W, (th_ - H) // 2 + H))

    r = blur_radius(t)
    if r > 0.3:
        if r > 7:                       # 大半径：缩小模糊再放大（快且等效）
            ds = 4
            small = img.resize((W // ds, H // ds), Image.BILINEAR)
            img = small.filter(ImageFilter.GaussianBlur(r / ds)).resize((W, H), Image.BILINEAR)
        else:
            img = img.filter(ImageFilter.GaussianBlur(r))

    # 恒定轻微色差 + 故障偏移 + 噪点 + 暗角 + 扫描线 + 雾感
    arr = np.asarray(img).astype(np.uint8)
    arr[..., 0] = np.roll(arr[..., 0], 1, axis=1)
    arr[..., 2] = np.roll(arr[..., 2], -1, axis=1)
    if genv > 0:
        arr = apply_glitch(arr, t)
    arr = np.clip(arr.astype(np.float32) * VIG * SCAN + HAZE +
                  nrng.normal(0, 2.2 + 3 * genv, (H, W, 1)), 0, 255).astype(np.uint8)

    frame = Image.fromarray(arr)
    ov = draw_texts(frame, t)
    if ov.getbbox():
        frame = Image.alpha_composite(frame.convert("RGBA"), ov).convert("RGB")
    # 结尾白化
    if t > 23.9:
        f = smooth((t - 23.9) / 1.0) * 0.75
        a = np.asarray(frame).astype(np.float32)
        a = a * (1 - f) + np.array([242, 246, 250], np.float32) * f
        frame = Image.fromarray(a.astype(np.uint8))
    return np.asarray(frame)

# ---------------------------------------------------------------- 音频
def make_audio():
    SR = 44100
    n = int(DUR * SR)
    t = np.arange(n) / SR
    mix = np.zeros(n)

    mix += np.sin(2 * np.pi * 55 * t) * 0.14 + np.sin(2 * np.pi * 55.6 * t) * 0.12
    for f0, ph in [(110, 0.0), (164.8, 1.3), (220, 2.1), (330, 0.7)]:
        mix += np.sin(2 * np.pi * f0 * t + ph) * 0.028 * (0.6 + 0.4 * np.sin(2 * np.pi * 0.07 * t + ph))

    noise = nrng.normal(0, 1, n)
    spec = np.fft.rfft(noise)
    freqs = np.fft.rfftfreq(n, 1 / SR)
    spec[freqs > 3800] = 0
    hiss = np.fft.irfft(spec, n) * 0.02

    riser = noise * ((t / 2.8).clip(0, 1) ** 2.2) * 0.12 * (t < 2.85)
    mix += hiss + riser

    k = 0.85
    while 3.4 < k < 22.8:                              # 心跳式低频脉冲
        i0 = int(k * SR)
        seg = int(0.4 * SR)
        tt = np.arange(min(seg, n - i0)) / SR
        mix[i0:i0 + len(tt)] += np.sin(2 * np.pi * 48 * tt) * np.exp(-tt * 16) * 0.20
        k += 0.85

    for g in GLITCHES:                                 # 故障爆点音
        i0 = int(max(0, g["t0"]) * SR)
        seg = int(min(g["dur"] + 0.08, 0.5) * SR)
        tt = np.arange(min(seg, n - i0)) / SR
        env = np.exp(-tt * 22) * g["mag"]
        fq = nrng.uniform(300, 950)
        burst = np.sign(np.sin(2 * np.pi * fq * tt)) * 0.10 + nrng.normal(0, 1, len(tt)) * 0.16
        burst = burst * env
        for st in (0.0, 0.07, 0.13):
            j0 = i0 + int(st * SR)
            jj = int(st * SR)
            ln = len(tt) - jj
            if ln > 0 and j0 + ln <= n:
                mix[j0:j0 + ln] += burst[:ln] * (1 if st == 0 else 0.6)

    for tx in TEXTS:                                   # 文字闪现的轻微 blip
        i0 = int(tx["t0"] * SR)
        seg = int(0.07 * SR)
        tt = np.arange(min(seg, n - i0)) / SR
        mix[i0:i0 + len(tt)] += np.sin(2 * np.pi * nrng.uniform(1100, 1700) * tt) * np.exp(-tt * 45) * 0.05

    i0 = int(2.82 * SR)                                # 对焦锁定咔哒
    tt = np.arange(int(0.12 * SR)) / SR
    mix[i0:i0 + len(tt)] += (nrng.normal(0, 1, len(tt)) * 0.22 +
                             np.sin(2 * np.pi * 640 * tt) * 0.10) * np.exp(-tt * 30)
    i0 = int(24.05 * SR)                               # 结尾低音
    tt = np.arange(int(0.9 * SR)) / SR
    mix[i0:i0 + len(tt)] += np.sin(2 * np.pi * 40 * tt) * np.exp(-tt * 5) * 0.24

    mix += 0.005 * np.sin(2 * np.pi * 50 * t)          # 极低频铺底
    fade_out = np.ones(n)
    fo = t > 23.8
    fade_out[fo] = np.clip(1 - (t[fo] - 23.8) / 0.9, 0, 1)
    mix *= fade_out

    mix = np.tanh(mix * 1.15) * 0.88
    right = np.roll(mix, 14) * 0.97
    st = np.stack([mix, right], axis=1)
    pcm = (st * 32767).astype(np.int16)
    with wave.open(TMPA, "wb") as wf:
        wf.setnchannels(2); wf.setsampwidth(2); wf.setframerate(SR)
        wf.writeframes(pcm.tobytes())

# ---------------------------------------------------------------- 主流程
def main():
    make_audio()
    print("audio ok")
    cmd = ["ffmpeg", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24",
           "-s", f"{W}x{H}", "-r", str(FPS), "-i", "pipe:0",
           "-c:v", "libx264", "-preset", "medium", "-crf", "18",
           "-pix_fmt", "yuv420p", TMPV]
    proc = subprocess.Popen(cmd, stdin=subprocess.PIPE,
                            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    for i in range(NF):
        proc.stdin.write(render_frame(i).tobytes())
        if i % 90 == 0:
            print(f"frame {i}/{NF}", flush=True)
    proc.stdin.close()
    proc.wait()
    subprocess.run(["ffmpeg", "-y", "-i", TMPV, "-i", TMPA,
                    "-c:v", "copy", "-c:a", "aac", "-b:a", "192k",
                    "-shortest", "-movflags", "+faststart", OUT],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    print("done:", OUT)

if __name__ == "__main__":
    main()
