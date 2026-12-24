"""Synthesize the ATW interface sounds with NumPy, SciPy and ffmpeg.

Run python scripts/generate_sounds.py to rebuild res/sounds/*.ogg.
All noise, instruments and room responses are generated here.
"""
import subprocess
from pathlib import Path

import numpy as np
from scipy.signal import butter, fftconvolve, iirpeak, lfilter, sosfilt

RATE = 48000
OUT = Path(__file__).resolve().parents[1] / "res" / "sounds"
TAU = 2 * np.pi
NAMES = {"C": 0, "C#": 1, "D": 2, "D#": 3, "E": 4, "F": 5, "F#": 6,
         "G": 7, "G#": 8, "A": 9, "A#": 10, "B": 11}


def hz(note):
    if not isinstance(note, str):
        return note
    return 440 * 2 ** ((NAMES[note[:-1]] + 12 * (int(note[-1]) - 4) - 9) / 12)


def times(seconds):
    return np.arange(round(seconds * RATE)) / RATE


def ease(x):
    x = np.clip(x, 0, 1)
    return x * x * (3 - 2 * x)


def envelope(t, attack, decay, release):
    """Let even the shortest layer lose its last few dB with zero end slope."""
    return (1 - np.exp(-t / attack)) * np.exp(-t / decay) * ease((t[-1] - t) / release)


def band(x, lo, hi):
    return sosfilt(butter(2, [lo, hi], "band", fs=RATE, output="sos"), x)


def tap(length, pitch, brightness, weight, seed):
    """The same felt-covered key, from a slider detent to the launch button."""
    t = times(length)
    rng = np.random.default_rng(seed)
    skin = band(rng.normal(size=len(t)), 1100, 5200) * np.exp(-t / .0045)
    skin += .18 * band(rng.normal(size=len(t)), 90, 900) * np.exp(-t / .012)
    # The pitch settles as the key compresses. Its octave damps quickly.
    phase = TAU * pitch * (t - .00052 * np.exp(-t / .009))
    body = (np.sin(phase) + .17 * np.sin(2 * phase) + .035 * np.sin(3 * phase))
    body *= np.exp(-t * 1.18 / (.10 + .07 * weight))
    body += .24 * (np.sin(2 * phase) + .12 * np.sin(4 * phase)) * np.exp(-t / .068)
    body *= (1 - np.exp(-t / .0018)) * .65 * weight
    return (skin * (.32 + .30 * brightness) + body) * envelope(t, .0008, .055 + .06 * weight, .035)


def tine(note, length, decay, attack=.003, bright=.5):
    """Soft struck ceramic. Upper modes stretch and damp faster than the body."""
    f, t = hz(note), times(length)
    phase = TAU * f * (t - .00016 * np.exp(-t / .012))
    y = np.sin(phase)
    for n, level in enumerate((.34, .17, .105, .066, .04, .027, .016), 2):
        if n * f > 9200:
            break
        mode = n * np.sqrt(1 + .00045 * (n * n - 1))
        y += bright * level * np.sin(mode * phase + .51 * n) * np.exp(-(n - 1) * t / (.44 * decay))
    return y * envelope(t, attack, decay, length * .36)


def air(length, peak, fall, centers, seed):
    """Brush through a moving, octave-wide band of air, independently in each ear."""
    t = times(length)
    size = 2048
    window = np.hanning(size)
    freq = np.fft.rfftfreq(size, 1 / RATE)
    # Overlap the windowed frames and compensate for narrower bands at low Hz.
    out = np.zeros((2, len(t) + 2 * size))
    noise = np.random.default_rng(seed).normal(size=out.shape)
    when, color = np.array(centers).T
    for i in range(0, len(t) + size, size // 4):
        center = np.exp(np.interp((i - size // 2) / RATE, when, np.log(color)))
        filt = np.exp(-(np.log2(np.maximum(1, freq) / center) / .84) ** 2)
        section = slice(i, i + size)
        spectrum = np.fft.rfft(noise[:, section] * window)
        out[:, section] += np.fft.irfft(spectrum * filt) * window / np.sqrt(np.mean(filt ** 2))
    shape = ease(t / peak) * np.exp(-(np.maximum(t - peak, 0) / fall) ** 1.65)
    return out[:, size:size + len(t)] * shape * ease((t[-1] - t) / (.25 * length)) / 1.5


def pad(notes, length, cutoff, seed):
    """A cluster of reeds for each key. Drift and harmonic damping move separately."""
    rng, t = np.random.default_rng(seed), times(length)
    out = np.zeros((2, len(t)))
    for note, level in notes:
        for pan, cents, gain in ((-.94, -3.5, .86), (.94, 3.5, .86), (0, 0, .72)):
            f = hz(note) * 2 ** ((cents + rng.uniform(-1, 1)) / 1200)
            drift = .001 * np.sin(TAU * rng.uniform(.13, .31) * t + rng.uniform(0, TAU))
            phase = TAU * f * np.cumsum(1 + drift) / RATE + rng.uniform(0, TAU)
            motion = np.sin(TAU * rng.uniform(.12, .27) * t + rng.uniform(0, TAU))
            cut = (cutoff[0] + (cutoff[1] - cutoff[0]) * ease(t / length)) * (1 + .15 * motion)
            voice = np.zeros_like(t)
            for n, amp in enumerate((1, .46, .265, .154, .10, .06, .036), 1):
                voice += amp * np.sin(n * phase) / np.sqrt(1 + (n * f / cut) ** 4)
            out += stereo(voice * (1 + .11 * motion), pan) * level * gain
    return out


def stereo(mono, pan):
    return np.stack([mono * np.sqrt((1 - pan) / 2), mono * np.sqrt((1 + pan) / 2)])


def room_response(decay):
    """Unequal first reflections followed by diffuse, progressively darker returns."""
    t = times(7 * decay)
    rng = np.random.default_rng(704)
    t0 = np.maximum(0, t - .012)
    out = np.zeros((2, len(t)))
    for c, taps in enumerate(((.009, .017, .031), (.013, .024, .036))):
        noise = rng.normal(size=len(t))
        late = band(noise, 145, 1400) * np.exp(-t0 / decay)
        late += band(noise, 1400, 6200) * np.exp(-t0 / (.36 * decay))
        out[c] = late * ease(t0 / .028) / np.sqrt(.5 * RATE * decay)
        for delay, gain in zip(taps, (.32, -.21, .17)):
            out[c, round(delay * RATE)] += gain
    return out * ease((t[-1] - t) / decay)


class Mix:
    def __init__(self, seconds):
        self.dry = np.zeros((2, round(seconds * RATE)))
        self.send = np.zeros_like(self.dry)

    def add(self, sound, at, gain=1, pan=0, room=.35):
        if sound.ndim == 1:
            sound = stereo(sound, pan)
        start = round(at * RATE)
        end = start + sound.shape[1]
        part = sound * gain
        self.dry[:, start:end] += part
        self.send[:, start:end] += part * room

    def finish(self, decay=.17, loop=False):
        # Some energy from either wall reaches the opposite ear.
        source = .76 * self.send + .24 * self.send[::-1]
        wet = fftconvolve(source, room_response(decay), axes=-1)
        length = self.dry.shape[1]
        result = self.dry + wet[:, :length]
        if loop:
            result[:, :wet.shape[1] - length] += wet[:, length:]
        else:
            n = min(length // 3, round(1.6 * decay * RATE))
            result[:, -n:] *= ease(np.linspace(1, 0, n))
        return result


def click():
    """A dry plastic button for packages without an installed game."""
    t = times(.11)
    rng = np.random.default_rng(212)
    noise = rng.standard_normal(len(t))
    # A short scrape, then the cap taps the housing.
    hit = noise * envelope(t, .0004, .005, .01)
    cap = band(hit, 620, 4200)
    for freq, width, gain in ((430, 160, 2.3), (1070, 95, 2.8), (1680, 210, 1.3)):
        b, a = iirpeak(freq, freq / width, fs=RATE)
        cap += gain * lfilter(b, a, hit)
    cap += .18 * band(noise, 240, 2200) * envelope(t, .001, .014, .04)
    cap *= ease((t[-1] - t) / .025)
    return np.stack((cap, cap))


def oink():
    """One breath. Round lips open to a nasal squeak, then close abruptly."""
    t = times(.325)
    rng = np.random.default_rng(517)
    pitch = np.interp(t, [0, .042, .094, .152, .19, .255], [125, 151, 165, 253, 227, 116])
    pitch *= 1 + .035 * np.sin(TAU * 38 * t) + .06 * rng.normal(size=len(t))
    phase = np.cumsum(pitch) / RATE
    pulses = np.exp(-((phase % 1 - .5) / .048) ** 2)
    breath = rng.normal(size=len(t))
    throat = (pulses - .085) * (1 + .24 * np.sin(np.pi * phase)) + .05 * breath

    def formant(freq, width):
        b, a = iirpeak(freq, freq / width, fs=RATE)
        return lfilter(b, a, throat)

    change = ease((t - .073) / .096)
    mouth = 1.35 * formant(555, 215) + 1.18 * formant(960, 245)
    snout = 1.1 * formant(390, 140) + 1.82 * formant(1940, 380) + .7 * formant(2620, 510)
    voice = mouth * (1 - change) + snout * change + .53 * formant(265, 145)
    voice = .4 * np.tanh(2.9 * voice)
    voice *= ease(t / .028) * ease((.267 - t) / .075)
    # A soft puff of air on the final k.
    puff = band(breath, 820, 3600) * ease((t - .253) / .006) * np.exp(-np.maximum(0, t - .259) / .014)
    return (voice + .21 * puff) * ease((t[-1] - t) / .025)


def techno():
    """A pig snorts, a loose metal crown settles on its head, and three bells of the menu's own ring for it."""
    m = Mix(1.40)
    m.add(oink(), 0, room=.18)
    rng = np.random.default_rng(518)
    # A soft landing under the rattle of the rim and the small loose points.
    t = times(.65)
    noise = rng.normal(size=len(t))
    m.add(band(noise, 190, 1360) * envelope(t, .0008, .019, .04), .43, 1.15)
    for at, pan, level in ((.43, 0, 1), (.458, -.31, .32), (.515, .37, .18), (.599, .12, .07)):
        strike = rng.normal(size=len(t)) * envelope(t, .00025, .0023, .01)
        ring = np.zeros_like(t)
        for freq, decay, gain in ((738, .135, .13), (1186, .19, .105), (1781, .105, .078),
                                  (2850, .15, .045), (3217, .087, .041), (4730, .062, .032)):
            b, a = iirpeak(freq, np.pi * freq * decay, fs=RATE)
            mode = lfilter(b, a, strike)
            ring += gain * mode / np.max(np.abs(mode))
        m.add(ring * ease((t[-1] - t) / .14), at, level, pan, .48)
    m.add(air(.64, .045, .147, [(0, 1750), (.14, 4830), (.49, 2800)], 519), .398, .023)
    for at, note, level, pan in ((.43, "D5", .30, -.25), (.505, "F#5", .27, .25), (.58, "A5", .33, 0)):
        m.add(tine(note, 1.40 - at - .01, .21, .003, .85), at, level, pan, .45)
    return m.finish(.16)


def hello():
    m = Mix(1.80)
    m.add(air(1.25, .136, .29, [(0, 400), (.24, 2120), (.8, 740)], 19), 0, .036)
    m.add(tap(.20, 244, .17, .75, 20), .014, .34, -.15)
    m.add(tine("D4", 1.62, .37, .012, .76), .016, .33, -.59, .56)
    m.add(tine("A4", 1.58, .36, .015, .82), .081, .22, .47, .48)
    m.add(tine("E5", 1.46, .29, .028), .122, .10, .12, .67)
    return m.finish(.22)


def grow():
    m = Mix(1.60)
    # The window reaches full size at .72. Let the air lead, then recede under the title.
    m.add(air(1.40, .455, .234, [(0, 230), (.29, 610), (.52, 1680), (.86, 670), (1.3, 310)], 22),
          0, .78, room=.24)
    m.add(air(1.27, .39, .25, [(0, 175), (.46, 395), (.83, 310)], 23), 0, .48, room=.18)
    t = times(1.35)
    glow = pad([("D4", .26), ("A4", .20), ("E5", .096)], 1.35, (440, 1560), 24)
    m.add(glow * ease(t / .46) * ease((1.13 - t) / .72), 0, room=.36)
    return m.finish(.125) * (.4 + .6 * ease(times(1.60) / .47))


def square():
    # UiSounds resamples A5 as far as F#6. Keep the high notes short and let
    # their soft attack carry over the bed without a long trail on every tile.
    m = Mix(1.40)
    m.add(tap(.15, hz("A4"), .21, .57, 25), .001, .54, room=.19)
    m.add(tine("A5", 1.1, .165, .005, .68), .002, .37, room=.31)
    m.add(air(.58, .009, .082, [(0, 3200), (.21, 960)], 26), .001, .032)
    return m.finish(.16)


def loading():
    """Four overlapping voicings. Common tones outlast each change of bass."""
    m = Mix(16)
    chords = [
        ([("D3", .81), ("A3", .83), ("D4", .68), ("E4", .43), ("A4", .35)], (510, 880)),
        ([("B2", .72), ("F#3", .47), ("A3", .59), ("D4", .75), ("F#4", .74)], (740, 1980)),
        ([("D3", .66), ("B3", .64), ("E4", .67), ("F#4", .43), ("A4", .59)], (1750, 730)),
        ([("A2", .73), ("E3", .56), ("A3", .83), ("B3", .52), ("D4", .62)], (780, 420)),
    ]
    t = times(6.5)
    window = np.sin(np.pi / 2 * ease(t / 2.5)) * np.sin(np.pi / 2 * ease((6.5 - t) / 2.5))
    for i, (notes, cutoff) in enumerate(chords):
        voice = pad(notes, 6.5, cutoff, 30 + i) * window
        # Wrap the last release, including its room send, onto the first attack.
        split = min(4 * (4 - i) * RATE, voice.shape[1])
        m.add(voice[:, :split], 4 * i)
        if split < voice.shape[1]:
            m.add(voice[:, split:], 0)
    for at, note, pan in ((1.48, "A4", -.66), (5.13, "D5", .55),
                          (7.62, "F#5", -.24), (10.85, "E5", .73)):
        m.add(tine(note, 3.9, .89, .24, .72), at, .26, pan, .82)
    m.add(air(13.6, 5.6, 3.7, [(0, 620), (5, 1800), (9, 1150), (13, 620)], 34), 1.1, .049)
    # Remove subsonic energy over one complete period without a filter transient.
    spectrum = np.fft.rfft(m.finish(.31, loop=True))
    spectrum[:, :50 * 16] = 0
    loop = np.fft.irfft(spectrum)
    # Cut close to a shallow zero crossing in both channels. Vorbis codes the
    # first and last blocks separately, so check the seam again after decoding.
    first = loop[:, :RATE]
    score = np.sum(first[:, 1:] ** 2 + 100 * np.diff(first) ** 2, axis=0)
    return np.roll(loop, -(1 + np.argmin(score)), axis=1)


def ready():
    m = Mix(5)
    # A sustained chord opens behind the felt strike. Let the bright upper
    # partials recede in time for the three button contacts.
    t = times(5)
    chord = pad([("D3", .53), ("A3", .82), ("D4", .70), ("F#4", .61), ("E5", .29)],
                5, (1560, 395), 41)
    m.add(chord * ease(t / .54) * np.exp(-np.maximum(t - .54, 0)), 0, .22, room=.61)
    for at, note, level, pan, decay in (
            (.015, "D3", .35, -.09, .76), (.038, "A3", .34, .28, .70),
            (.048, "D4", .43, -.58, .85), (.091, "F#4", .33, .52, .81),
            (.116, "A4", .24, -.27, .67), (.149, "E5", .14, .69, .51),
            (.170, "D6", .082, -.63, .43)):
        m.add(tine(note, 4.6, decay, .012, .94), at, level, pan, .52)
    m.add(air(2.6, .155, .24, [(0, 560), (.22, 2180), (.92, 800)], 42), 0, .076)
    m.add(air(1.65, .14, .16, [(0, 1920), (.18, 4850), (.68, 1780)], 43), .032, .025)
    for i, (note, pitch) in enumerate((("A4", 280), ("D5", 320), ("D4", 367))):
        at, pan = .33 + i * .055, (i - 1) * .38
        contact = tap(.19, pitch, .86, .94, 44 + i) * np.exp(-times(.19) / .031)
        m.add(contact, at, 1.42, pan, .22)
        m.add(tine(note, .86, .083, .002, 1.33), at + .002, .35, pan, .40)
    return m.finish(.40)


def tiles(m):
    """Break each letter into flecks, then seat the pieces in a single impact."""
    rng = np.random.default_rng(50)
    notes = ("D4", "A4", "D5", "F#4", "A4", "E5", "D5", "A4", "D5")
    for i, note in enumerate(notes):
        start = i * .046
        side = (i - 4) * .216
        m.add(tap(.123, 375 + i * 23, .64, .65, 60 + i), start, .33, side, .42)
        for j in range(4):
            fleck = tine(rng.choice(("D5", "F#5", "A5", "D6")), .195, .028, .0014, 1.14)
            m.add(fleck, start + j * .023 + rng.uniform(.003, .021),
                  rng.uniform(.024, .068), side + rng.uniform(-.12, .12), .54)
        land = start + .505
        m.add(tap(.16, 304 + i * 13, .45, .81, 70 + i), land, .34, side, .32)
        ring = tine(note, 2.28, .34, .004, .99)
        m.add(ring, land, .179, side * .89, .61)


def letters():
    m = Mix(3.40)
    tiles(m)
    m.add(air(1.68, .58, .28, [(0, 2200), (.36, 960), (.83, 2820), (1.3, 920)], 80), 0, .034)
    return m.finish(.28)


def close():
    m = Mix(2)
    m.add(air(1.4, .128, .30, [(0, 1650), (.2, 730), (.61, 275)], 84), .004, .044)
    m.add(tine("A4", 1.44, .27, .009, .75), .004, .19, .39, .46)
    m.add(tine("D4", 1.81, .39, .013, .69), .079, .31, -.61, .56)
    m.add(tap(.28, 169, .24, .89, 85), .131, .52, room=.26)
    m.add(tine("A3", 1.66, .34, .022), .132, .17, .05, .54)
    return m.finish(.22)


# Peak targets in dBFS, before the launcher sums voices and applies tanh.
LEVEL = {"hello": -16, "click": -4, "techno": -14, "grow": -19, "letters": -15,
         "square": -22.5, "loading": -22, "ready": -9, "close": -17}


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for name, build in (("hello", hello), ("click", click), ("techno", techno), ("grow", grow),
                        ("letters", letters), ("square", square), ("loading", loading),
                        ("ready", ready), ("close", close)):
        sound = build()
        sound *= 10 ** (LEVEL[name] / 20) / np.max(np.abs(sound))
        path = OUT / f"{name}.ogg"
        # Short Ogg pages also keep the first and last packet of a click on
        # separate pages. The decoder can account for encoder delay exactly.
        quality = "10" if name == "loading" else "7"
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE),
                        "-ac", "2", "-i", "-", "-c:a", "libvorbis", "-q:a", quality,
                        "-page_duration", "100000",
                        "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact",
                        str(path)], input=sound.T.astype("<f4").tobytes(), check=True)
        print(f"{name:8} {sound.shape[1] / RATE:5.2f} s  {LEVEL[name]:5.1f} dBFS  {path.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
