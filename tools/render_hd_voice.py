"""Renders every bundled umpire clip in studio quality with VoxCPM2 (free, open source, Apache 2.0).

VoxCPM2 makes 48 kHz speech. Each voice is copied from one short reference clip in
tools/voice_refs, so all of a voice's clips sound like the same person. The references were
made once with VoxCPM2's voice design (a written description of the voice, kept in REFS below).

Two steps, so the sound can be tuned without rendering again:

  python render_hd_voice.py render <tools dir> <raw dir> <voice> [<voice> ...]
      Slow (CPU: about 5 to 10 s per clip). Writes raw 48 kHz WAVs to <raw dir>/<voice>/<id>.wav
      and skips clips that are already there, so it can be stopped and resumed.
  python render_hd_voice.py master <tools dir> <raw dir> <app/src dir> [<voice> ...]
      Fast. Trims, masters gently and writes 48 kHz Vorbis .ogg files into the app's assets.

Needs: pip install voxcpm soundfile pyloudnorm, plus ffmpeg. The model downloads once
(about 5 GB) from Hugging Face. Nothing is paid per call: the clips are rendered once and bundled.
"""
import json, os, re, subprocess, sys, tempfile, time
import numpy as np, soundfile as sf

HERE = os.path.dirname(os.path.abspath(__file__))
SR = 48000

# voice -> language, the reference clip's words and the voice design prompt it was made from.
REFS = {
    "george": ("en", "Game, Blue. Four three. Change ends.",
               "A calm, confident British male tennis umpire in his forties, warm deep voice, clear diction, close studio microphone"),
    "emma": ("en", "Set, Red. Six four.",
             "A calm, confident British female tennis umpire in her thirties, warm clear voice, close studio microphone"),
    "alex": ("es", "Juego, azules. Cuatro tres. Cambio de lado.",
             "Un árbitro de pádel español, hombre de cuarenta años, voz cálida y grave, tranquilo y claro, micrófono de estudio"),
    "dora": ("es", "Set, rojos. Seis cuatro.",
             "Una árbitra de pádel española, mujer de treinta años, voz cálida y clara, tranquila, micrófono de estudio"),
    "arena_en": ("en", "Game, set and match. Victory, Blue!",
                 "A deep, booming male arena announcer, huge energy, hyped, powerful chest voice, big stadium"),
    "arena_es": ("es", "¡Juego, set y partido! ¡Victoria azul!",
                 "Un locutor de estadio español, voz masculina muy grave y potente, épico y emocionado, gran arena"),
}

# Català, 한국어 and Bisaya are web only (PadelPop on the web, short script). Each of the three announcers speaks them in
# its own voice: cloned from its English reference without the reference's words, so no English accent carries over.
# voice -> (language, reference clip). Mastered straight to AAC in web/public/voice/<voice>/.
WEB_LANGS = ("ca", "ko", "ceb")
WEB_VOICES = {f"{base}_{l}": (l, ref) for base, ref in (("george", "george"), ("emma", "emma"), ("arena", "arena_en")) for l in WEB_LANGS}

# Courtside mastering: cut rumble, bring every clip to TARGET_LUFS, then a soft peak limiter
# (about 1 to 2 dB on the loudest syllables). VoxCPM2's speech is already even, so no compressor:
# the old chain's hard squashing is what made the Kokoro clips sound scratchy.
TARGET_LUFS = -12.0
COMP = "highpass=f=70"
LIMIT = "alimiter=limit=0.89:attack=4:release=60:level=false"


def clips_for(voice, tools):
    """[(id, text, asset folder under app/src)] for one voice."""
    if voice in WEB_VOICES:
        lang = WEB_VOICES[voice][0]
        short = json.load(open(os.path.join(tools, f"clips_v3_{lang}.json")))
        return [(i, t, None) for i, t in short.items()]
    lang = REFS[voice][0]
    classic = json.load(open(os.path.join(tools, f"clips_{lang}.json")))
    short = json.load(open(os.path.join(tools, f"clips_v3_{lang}.json")))
    if voice.startswith("arena"):
        # PadelPop's Arena pack: every classic clip, every short-script clip and the hype lines.
        allc = dict(classic); allc.update(short)
        return [(i, t, f"v3/assets/voice/{voice}") for i, t in allc.items()]
    # The HD clips go to PadelPop's own assets (v3), which replace the shared main/ ones in that app only,
    # so the classic Padel Umpire keeps its original voices.
    out = [(i, t, f"v3/assets/voice/{voice}") for i, t in classic.items()]
    out += [(i, t, f"v3/assets/voice/{voice}") for i, t in short.items() if i.startswith("s_")]
    return out


def spoken(text, lang):
    if text.upper() == text:
        # Hype lines are written in capitals; read them as words, not letter by letter.
        text = re.sub(r"(^|[.!?¡]\s*)(\w)", lambda m: m.group(1) + m.group(2).upper(), text.lower())
    if lang == "en":
        text = re.sub(r"\bTeam A\b", "Team A,", text).replace("A,,", "A,").replace("A,.", "A.")
    return text


def render(tools, raw, voices):
    import torch
    torch.set_num_threads(int(os.environ.get("THREADS", "4")))
    from voxcpm import VoxCPM
    m = VoxCPM.from_pretrained("openbmb/VoxCPM2", load_denoiser=False, optimize=False, device="cpu")
    assert m.tts_model.sample_rate == SR
    part, parts = (int(x) for x in os.environ.get("PART", "0/1").split("/"))
    for voice in voices:
        web = voice in WEB_VOICES
        lang, ref_text, _ = (WEB_VOICES[voice][0], None, None) if web else REFS[voice]
        ref = os.path.join(HERE, "voice_refs", f"{WEB_VOICES[voice][1] if web else voice}.flac")
        d = os.path.join(raw, voice); os.makedirs(d, exist_ok=True)
        todo = [(i, t) for n, (i, t, _) in enumerate(clips_for(voice, tools)) if n % parts == part]
        for n, (cid, text) in enumerate(todo):
            p = os.path.join(d, cid + ".wav")
            if os.path.exists(p): continue
            t0 = time.time()
            if web: a = m.generate(text=spoken(text, lang), reference_wav_path=ref, cfg_value=2.0, inference_timesteps=10)
            else: a = m.generate(text=spoken(text, lang), reference_wav_path=ref, prompt_wav_path=ref,
                                 prompt_text=ref_text, cfg_value=2.0, inference_timesteps=10)
            sf.write(p + ".tmp.wav", np.asarray(a, dtype=np.float32), SR)
            os.replace(p + ".tmp.wav", p)
            print(voice, f"{n + 1}/{len(todo)}", cid, f"{len(a) / SR:.1f}s in {time.time() - t0:.0f}s", flush=True)
        print(voice, "rendered", flush=True)


def trim(a, sr):
    """Cut leading and trailing silence, keeping a short natural lead-in and tail."""
    env = np.convolve(np.abs(a), np.ones(int(0.01 * sr)) / int(0.01 * sr), mode="same")
    nz = np.where(env > max(0.004, env.max() * 0.02))[0]
    if not len(nz): return a
    a = a[max(0, nz[0] - int(0.04 * sr)): nz[-1] + int(0.12 * sr)].copy()
    fade = int(0.01 * sr)
    a[:fade] *= np.linspace(0, 1, fade); a[-fade:] *= np.linspace(1, 0, fade)
    return a


def ff(src, dst, af):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", src, "-af", af, dst], check=True)


def master(tools, raw, src_root, voices):
    import pyloudnorm as pyln
    meter = pyln.Meter(SR, block_size=0.2)
    for voice in voices:
        seen = {}
        for cid, _, folder in clips_for(voice, tools):
            w = os.path.join(raw, voice, cid + ".wav")
            if not os.path.exists(w): sys.exit(f"missing {w}: render it first")
            seen.setdefault(folder, set()).add(cid)
            a, sr = sf.read(w, dtype="float32")
            a = trim(a, sr)
            with tempfile.TemporaryDirectory() as tmp:
                t1, t2, t3 = (os.path.join(tmp, f"{k}.wav") for k in "abc")
                sf.write(t1, a, sr)
                ff(t1, t2, COMP)
                b, _ = sf.read(t2, dtype="float32")
                b = np.pad(b, (0, max(0, int(0.45 * sr) - len(b))))  # the meter needs a few blocks
                lufs = meter.integrated_loudness(b)
                b = b[:len(a)] * 10 ** ((TARGET_LUFS - lufs) / 20) if np.isfinite(lufs) else b[:len(a)]
                sf.write(t2, b, sr, subtype="FLOAT")
                ff(t2, t3, LIMIT)
                if folder is None:
                    # Web only: AAC like the rest of the web voices, at 64 kbps since these clips are short and speech only.
                    out = os.path.join(HERE, "..", "web", "public", "voice", voice, cid + ".m4a"); os.makedirs(os.path.dirname(out), exist_ok=True)
                    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", t3, "-c:a", "aac", "-b:a", "64k", "-ac", "1",
                                    "-ar", str(SR), "-movflags", "+faststart", out], check=True)
                    continue
                out = os.path.join(src_root, folder, cid + ".ogg"); os.makedirs(os.path.dirname(out), exist_ok=True)
                subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", t3, "-ac", "1", "-ar", str(SR),
                                "-c:a", "libvorbis", "-q:a", "5", out], check=True)
        if voice in WEB_VOICES:
            d = os.path.join(HERE, "..", "web", "public", "voice", voice)
            ids = seen[None]
            for f in os.listdir(d):
                if f.endswith(".m4a") and f[:-4] not in ids: os.remove(os.path.join(d, f))
            json.dump(sorted(ids), open(os.path.join(d, "index.json"), "w"))
            print(voice, "mastered", flush=True)
            continue
        for folder, ids in seen.items():
            d = os.path.join(src_root, folder)
            for f in os.listdir(d):
                if f.endswith(".ogg") and f[:-4] not in ids: os.remove(os.path.join(d, f))
        print(voice, "mastered", flush=True)


if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "render": render(sys.argv[2], sys.argv[3], sys.argv[4:] or list(REFS) + list(WEB_VOICES))
    elif cmd == "master": master(sys.argv[2], sys.argv[3], sys.argv[4], sys.argv[5:] or list(REFS))
    else: sys.exit(__doc__)
