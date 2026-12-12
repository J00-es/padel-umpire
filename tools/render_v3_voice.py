"""Renders PadelPop's (v3) extra voice clips with the free local Kokoro-82M model (kokoro-onnx).

Usage: python render_v3_voice.py <tools dir> <app/src/v3/assets/voice dir> [en|es] [calm|arena]
Needs model/model.onnx and model/voices.npz in the working directory, plus ffmpeg.

calm:  the short-script clips (clips_v3_<lang>.json, ids s_*) for George, Emma, Alex and Dora.
       Their other clips are the classic ones in app/src/main/assets/voice and are shared.
arena: the whole Arena pack: every classic clip, every short-script clip and the hype lines.
       Kokoro's deepest male voice, pitched down, with a short arena echo and heavy compression.
Nothing is paid per call: the clips are rendered once and bundled in the app.
"""
import json, sys, os, re, subprocess, tempfile, numpy as np, soundfile as sf
from kokoro_onnx import Kokoro

CALM = {
    "en": ("en-gb", [("bm_george", "george", 0.9), ("bf_emma", "emma", 0.92)]),
    "es": ("es", [("em_alex", "alex", 0.92), ("ef_dora", "dora", 0.92)]),
}
ARENA = {"en": ("en-gb", "bm_lewis", "arena_en", 0.88), "es": ("es", "em_santa", "arena_es", 0.9)}
LOUD = "acompressor=threshold=0.03:ratio=8:attack=1:release=50,alimiter=limit=0.4:attack=1:release=20:level=false"
# Lower pitch (rate trick, tempo restored), a short arena slap-back, then squash it hard.
HYPE = ("asetrate=24000*0.84,aresample=24000,atempo=1.12,"
        "aecho=0.85:0.55:45|90:0.28|0.16,"
        "acompressor=threshold=0.015:ratio=14:attack=1:release=60:makeup=2,"
        "alimiter=limit=0.45:attack=1:release=20:level=false")

tools, out = sys.argv[1], sys.argv[2]
langs = [a for a in sys.argv[3:] if a in ("en", "es")] or ["en", "es"]
kinds = [a for a in sys.argv[3:] if a in ("calm", "arena")] or ["calm", "arena"]
k = Kokoro("model/model.onnx", "model/voices.npz")


def render(text, voice, speed, code, chain, path):
    a, sr = k.create(text, voice=voice, speed=speed, lang=code)
    a = np.asarray(a, dtype=np.float32)
    nz = np.where(np.abs(a) > 0.01)[0]
    if len(nz): a = a[max(0, nz[0] - int(0.03 * sr)): nz[-1] + int(0.08 * sr)]
    a = a / (np.max(np.abs(a)) or 1.0) * 0.89
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as t: wav = t.name
    sf.write(wav, a, sr)
    loud = wav + ".loud.wav"
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-af", chain, loud], check=True)
    b, _ = sf.read(loud, dtype="float32")
    b = b / (np.max(np.abs(b)) or 1.0) * 0.912
    sf.write(loud, b, sr)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", loud, "-ac", "1", "-ar", "24000", "-c:a", "libvorbis", "-q:a", "4", path], check=True)
    os.remove(wav); os.remove(loud)


def spoken(text, lang):
    if text.isupper() or text.upper() == text:
        # Hype lines are written in capitals; espeak would spell some of them ("ACE") letter by letter.
        text = re.sub(r"(^|[.!?¡]\s*)(\w)", lambda m: m.group(1) + m.group(2).upper(), text.lower())
    # Without a tiny pause Kokoro reads "Team A leads" as the article "a".
    return re.sub(r"Team A (?=\w)", "Team A, ", text) if lang == "en" else text


for lang in langs:
    short = json.load(open(os.path.join(tools, f"clips_v3_{lang}.json")))
    if "calm" in kinds:
        code, voices = CALM[lang]
        calm = {i: t for i, t in short.items() if i.startswith("s_")}
        for voice, folder, speed in voices:
            d = os.path.join(out, folder); os.makedirs(d, exist_ok=True)
            for f in os.listdir(d):
                if f.endswith(".ogg") and f[:-4] not in calm: os.remove(os.path.join(d, f))
            for cid, text in calm.items():
                p = os.path.join(d, cid + ".ogg")
                if not os.path.exists(p): render(spoken(text, lang), voice, speed, code, LOUD, p)
            print(folder, "done", flush=True)
    if "arena" in kinds:
        code, voice, folder, speed = ARENA[lang]
        clips = json.load(open(os.path.join(tools, f"clips_{lang}.json")))
        clips.update(short)
        d = os.path.join(out, folder); os.makedirs(d, exist_ok=True)
        for f in os.listdir(d):
            if f.endswith(".ogg") and f[:-4] not in clips: os.remove(os.path.join(d, f))
        for cid, text in clips.items():
            p = os.path.join(d, cid + ".ogg")
            if os.path.exists(p): continue
            # Hype lines are shouted: a touch faster, all exclamation.
            render(spoken(text, lang), voice, speed * (1.06 if cid.startswith("hype_") else 1.0), code, HYPE, p)
        print(folder, "done", flush=True)
