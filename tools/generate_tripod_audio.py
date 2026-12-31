#!/usr/bin/env python3
"""Generate original cinematic-mechanical tripod sounds as Minecraft Vorbis OGG files."""
from __future__ import annotations

import os
import pathlib
import subprocess
import sys

import numpy as np
import soundfile as sf

SR = 44100
OUT = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "build/generated/alienResources/assets/alien/sounds")
OUT.mkdir(parents=True, exist_ok=True)
rng = np.random.default_rng(20261229)


def env_adsr(t, dur, attack=0.05, release=0.4, sustain=1.0):
    a = np.clip(t / max(attack, 1e-4), 0.0, 1.0)
    r = np.clip((dur - t) / max(release, 1e-4), 0.0, 1.0)
    return np.minimum(a, r) * sustain


def normalize(x, peak=0.88):
    maximum = float(np.max(np.abs(x)))
    if maximum < 1e-9:
        return x.astype(np.float32)
    return (x / maximum * peak).astype(np.float32)


def write_ogg(name, samples, peak=0.92):
    wav = OUT / (name + ".wav")
    ogg = OUT / (name + ".ogg")
    sf.write(str(wav), normalize(samples, peak), SR, subtype="PCM_16")
    subprocess.run([
        "ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
        "-i", str(wav), "-ac", "1", "-ar", str(SR),
        "-c:a", "libvorbis", "-q:a", "4", str(ogg)
    ], check=True)
    wav.unlink(missing_ok=True)
    print(f"Generated {ogg.name}: {ogg.stat().st_size} bytes")


# Distant warning horn: layered low machine resonances with a descending tail and outdoor echo.
dur = 4.8
t = np.arange(int(SR * dur), dtype=np.float64) / SR
env = env_adsr(t, dur, attack=0.95, release=1.25)
progress = np.clip((t - 0.65) / 3.65, 0.0, 1.0)
f0 = 58.0 - 11.0 * progress + 0.8 * np.sin(2.0 * np.pi * 0.17 * t)
phase = 2.0 * np.pi * np.cumsum(f0) / SR
base = np.zeros_like(t)
for mult, amp, detune in [(1, 0.55, 0), (2.01, 0.24, 0.8), (2.98, 0.18, -0.6),
                          (4.03, 0.11, 1.3), (5.07, 0.06, -1.0), (6.02, 0.035, 0.45)]:
    base += amp * np.sin(phase * mult + detune + 0.05 * np.sin(2.0 * np.pi * (0.21 + mult * 0.03) * t))
noise = rng.normal(0.0, 1.0, len(t))
breath = np.convolve(noise, np.ones(360) / 360.0, mode="same")
breath /= max(float(np.max(np.abs(breath))), 1e-8)
base += 0.07 * breath * np.sin(2.0 * np.pi * (f0 * 0.5) * t)
horn = base * env
for delay, gain in [(0.19, 0.26), (0.37, 0.16), (0.61, 0.10), (0.93, 0.055)]:
    offset = int(delay * SR)
    horn[offset:] += base[:-offset] * env[:-offset] * gain
write_ogg("tripod_horn", horn * 0.8)

# Heavy footfall: a deep ground-shock, compressed steel plate and long mechanical rumble.
# Entirely original synthesis; no film or game recording is sampled.
dur = 1.95
t = np.arange(int(SR * dur), dtype=np.float64) / SR
impact_env = np.exp(-t * 2.35)
pitch = 39.0 - 16.0 * (1.0 - np.exp(-t * 1.8)) + 0.55 * np.sin(2.0 * np.pi * 0.72 * t)
phase = 2.0 * np.pi * np.cumsum(pitch) / SR

# Sub-bass pressure wave plus audible upper harmonics so the hit still reads on ordinary speakers.
sub = (0.78 * np.sin(phase)
       + 0.34 * np.sin(phase * 1.49 + 0.22)
       + 0.20 * np.sin(phase * 2.03 + 0.61)
       + 0.12 * np.sin(phase * 2.97 + 1.02)) * impact_env

body = np.zeros_like(t)
for freq, amp, decay, detune in [
        (54.0, 0.48, 3.6, -0.8), (76.0, 0.30, 4.8, 0.5),
        (112.0, 0.22, 6.3, -1.4), (158.0, 0.14, 7.8, 1.2)]:
    body += amp * np.sin(2.0 * np.pi * (freq + detune) * t + 0.25) * np.exp(-t * decay)

# Initial ground impact: a short broadband crack layered over a low, filtered thump.
noise = rng.normal(0.0, 1.0, len(t))
short_noise = noise * np.exp(-t * 52.0)
kernel = np.ones(72, dtype=np.float64) / 72.0
low_noise = np.convolve(short_noise, kernel, mode="same")
crack = short_noise * 0.11 + low_noise * 1.9

# Massive steel resonances decay at different rates; the detuned modes create a heavy hollow clang.
steel = np.zeros_like(t)
for freq, amp, decay, phase_offset in [
        (92.0, 0.24, 4.4, 0.2), (184.0, 0.33, 5.0, 1.1),
        (276.0, 0.26, 6.2, 0.4), (418.0, 0.21, 7.7, 2.0),
        (635.0, 0.13, 9.0, 0.7), (915.0, 0.08, 11.0, 1.8),
        (1370.0, 0.045, 15.0, 0.1)]:
    steel += amp * np.sin(2.0 * np.pi * freq * t + phase_offset) * np.exp(-t * decay)

# A second smaller rebound and a long low-frequency tail make the footfall feel enormous.
rebound = np.zeros_like(t)
for delay, gain, rebound_pitch in [(0.16, 0.30, 34.0), (0.38, 0.18, 30.0), (0.67, 0.10, 26.0)]:
    start = int(delay * SR)
    tail = t[start:] - delay
    rebound[start:] += gain * (
        np.sin(2.0 * np.pi * rebound_pitch * tail)
        + 0.32 * np.sin(2.0 * np.pi * (rebound_pitch * 2.2) * tail + 0.5)
    ) * np.exp(-tail * 5.2)

air = rng.normal(0.0, 1.0, len(t)) * np.exp(-np.maximum(t - 0.12, 0.0) * 7.0) * (t > 0.12)
air = np.convolve(air, np.ones(180) / 180.0, mode="same") * 0.42
step = sub * 0.95 + body * 0.86 + crack * 0.55 + steel * 0.92 + rebound + air
step = np.tanh(step * 1.55)
write_ogg("tripod_step", step, peak=0.98)

# Probe servo: piston extension, strained motor sweep, then a short locking clack.
dur = 1.15
t = np.arange(int(SR * dur), dtype=np.float64) / SR
sweep = 115.0 + 255.0 * np.sin(np.clip(t / 0.83, 0.0, 1.0) * np.pi / 2.0) ** 1.35
phase = 2.0 * np.pi * np.cumsum(sweep) / SR
motor = np.sin(phase) + 0.30 * np.sin(phase * 2.03) + 0.14 * np.sin(phase * 3.1)
motor *= np.exp(-np.maximum(t - 0.78, 0.0) * 9.0) * np.clip(t / 0.06, 0.0, 1.0)
mod = 0.65 + 0.35 * np.sin(2.0 * np.pi * 17.0 * t)
clack = np.sin(2.0 * np.pi * 970.0 * t) * np.exp(-np.maximum(t - 0.82, 0.0) * 24.0) * (t > 0.82) * 0.32
write_ogg("tripod_servo", motor * mod * 0.42 + clack)

# Metallic damage response: ringing alloy shell, never a fleshy or bone-like hit.
dur = 0.95
t = np.arange(int(SR * dur), dtype=np.float64) / SR
hit_env = np.exp(-t * 5.8)
hit = (np.sin(2.0 * np.pi * 235.0 * t + 0.4) * 0.5
       + np.sin(2.0 * np.pi * 512.0 * t) * 0.5
       + np.sin(2.0 * np.pi * 920.0 * t + 1.1) * 0.28
       + np.sin(2.0 * np.pi * 1480.0 * t + 0.7) * 0.12) * hit_env
hit += rng.normal(0.0, 1.0, len(t)) * np.exp(-t * 58.0) * 0.12
write_ogg("tripod_hit", hit)

# Shutdown: power rail falls in pitch and dissolves into a thin electrical resonance.
dur = 2.4
t = np.arange(int(SR * dur), dtype=np.float64) / SR
pitch = 104.0 - 56.0 * np.clip(t / 1.7, 0.0, 1.0)
phase = 2.0 * np.pi * np.cumsum(pitch) / SR
shutdown = (np.sin(phase) + 0.24 * np.sin(phase * 2.02) + 0.1 * np.sin(phase * 3.0)) * np.exp(-t * 1.5)
shutdown += 0.08 * np.sin(2.0 * np.pi * 1860.0 * t) * np.exp(-t * 5.0)
shutdown *= np.clip(t / 0.15, 0.0, 1.0)
write_ogg("tripod_shutdown", shutdown)


# Thermal lance charge: a rising pressure oscillator, electrical chatter and growing harmonic load.
dur = 2.75
t = np.arange(int(SR * dur), dtype=np.float64) / SR
progress = np.clip(t / dur, 0.0, 1.0)
charge_pitch = 42.0 + 178.0 * progress ** 1.22 + 3.5 * np.sin(2.0 * np.pi * 0.38 * t)
phase = 2.0 * np.pi * np.cumsum(charge_pitch) / SR
pulse_rate = 5.0 + 13.0 * progress
pulse = 0.72 + 0.28 * np.sin(2.0 * np.pi * pulse_rate * t)
charge_hum = (np.sin(phase) * 0.56
              + np.sin(phase * 1.98 + 0.42) * 0.25
              + np.sin(phase * 3.04 + 1.1) * 0.14
              + np.sin(phase * 5.02 + 0.3) * 0.07)
static = rng.normal(0.0, 1.0, len(t))
static_low = np.convolve(static, np.ones(120) / 120.0, mode="same")
static_high = static - static_low
charge_env = env_adsr(t, dur, attack=0.42, release=0.32) * (0.22 + 0.78 * progress)
charge_sound = (charge_hum * pulse + static_low * 0.15 + static_high * (0.025 + 0.045 * progress))
charge_sound *= charge_env
write_ogg("tripod_charge", charge_sound, peak=0.96)

# Thermal lance firing: a dense, sustained low-frequency beam with an abrasive electrical edge.
dur = 1.55
t = np.arange(int(SR * dur), dtype=np.float64) / SR
beam_pitch = 91.0 + 9.0 * np.sin(2.0 * np.pi * 0.31 * t) + 2.0 * np.sin(2.0 * np.pi * 1.7 * t)
phase = 2.0 * np.pi * np.cumsum(beam_pitch) / SR
beam_body = (np.sin(phase) * 0.48
             + np.sin(phase * 1.51 + 0.7) * 0.24
             + np.sin(phase * 2.03 + 1.4) * 0.22
             + np.sin(phase * 4.02 + 0.2) * 0.12
             + np.sin(2.0 * np.pi * 415.0 * t) * 0.08)
beam_noise = rng.normal(0.0, 1.0, len(t))
beam_noise = np.convolve(beam_noise, np.ones(45) / 45.0, mode="same")
beam_mod = 0.84 + 0.16 * np.sin(2.0 * np.pi * 31.0 * t + 0.6)
beam_env = env_adsr(t, dur, attack=0.035, release=0.42)
beam_sound = (beam_body * beam_mod + beam_noise * 0.22) * beam_env
beam_sound = np.tanh(beam_sound * 1.7)
write_ogg("tripod_heat_ray", beam_sound, peak=0.98)
