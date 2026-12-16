#!/usr/bin/env python3
"""
배경음악 반복 구간 만들기: 받은 곡(mp3·wav)에서 [시작, 시작+길이] 를 잘라
끝 C초를 처음 C초에 겹쳐(크로스페이드) 이음매 없이 도는 wav(44.1 kHz, 스테레오, 16비트)로 만든다.
소리 크기는 기존 등반 음악(climb1.wav)의 RMS 에 맞춘다.

  python3 tools/make_loop.py 입력.mp3 출력.wav --start 20 --length 70 --fade 3
"""
import argparse, subprocess, sys, wave
import numpy as np

SR = 44100
REF = "src/main/resources/mommy/client/ui/sound/climb1.wav"

def decode(path):
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-f", "s16le", "-ac", "2", "-ar", str(SR), "-"],
                         check=True, capture_output=True).stdout
    return np.frombuffer(raw, dtype=np.int16).reshape(-1, 2).astype(np.float64) / 32768.0

def rms(x):
    return float(np.sqrt(np.mean(x ** 2)) + 1e-12)

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("src"); ap.add_argument("dst")
    ap.add_argument("--start", type=float, default=0.0)
    ap.add_argument("--length", type=float, default=70.0)
    ap.add_argument("--fade", type=float, default=3.0)
    ap.add_argument("--gain", type=float, default=1.0, help="기준 크기에 곱할 값")
    ap.add_argument("--once", action="store_true", help="반복하지 않는 곡(우승 등): 크로스페이드 대신 끝을 서서히 줄임")
    a = ap.parse_args()
    x = decode(a.src)
    s, n, f = int(a.start * SR), int(a.length * SR), int(a.fade * SR)
    if a.once:
        seg = x[s:s + n].copy()
        k = min(f, len(seg))
        seg[-k:] *= np.linspace(1, 0, k)[:, None]
    else:
        if s + n + f > len(x):
            sys.exit(f"곡이 짧다: {len(x)/SR:.1f}초, 필요 {(s+n+f)/SR:.1f}초")
        seg = x[s:s + n].copy()
        tail = x[s + n:s + n + f]
        t = np.linspace(0, 1, f)[:, None]
        # 같은 힘 크로스페이드: 끝에서 이어지는 소리(tail)가 줄어들며 처음 소리가 커진다
        seg[:f] = seg[:f] * np.sqrt(t) + tail * np.sqrt(1 - t)
    ref = decode(REF)
    seg *= rms(ref) / rms(seg) * a.gain
    peak = np.max(np.abs(seg))
    if peak > 0.97:
        seg *= 0.97 / peak
    out = (seg * 32767).astype(np.int16)
    with wave.open(a.dst, "wb") as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(out.tobytes())
    print(f"{a.dst}: {len(out)/SR:.1f}초, rms {rms(seg):.3f}, 최고 {np.max(np.abs(seg)):.2f}")

if __name__ == "__main__":
    main()
