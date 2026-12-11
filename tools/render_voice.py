"""Renders the bundled umpire voices with the free local Kokoro-82M model (kokoro-onnx).

Usage: python render_voice.py <tools dir with clips_en.json / clips_es.json> <assets/voice dir> [en|es]
Needs model/model.onnx and model/voices.npz in the working directory, plus ffmpeg.
"""
import json, sys, os, re, subprocess, tempfile, numpy as np, soundfile as sf
from kokoro_onnx import Kokoro

VOICES = {
    "en": ("en-gb", [("bm_george", "george", 0.9), ("bf_emma", "emma", 0.92)]),
    "es": ("es", [("em_alex", "alex", 0.92), ("ef_dora", "dora", 0.92)]),
}
LOUD = "acompressor=threshold=0.03:ratio=8:attack=1:release=50,alimiter=limit=0.4:attack=1:release=20:level=false"
tools, out = sys.argv[1], sys.argv[2]
langs = sys.argv[3:] or list(VOICES)
k = Kokoro("model/model.onnx", "model/voices.npz")
for lang in langs:
    clips = json.load(open(os.path.join(tools, f"clips_{lang}.json")))
    code, voices = VOICES[lang]
    for voice, folder, speed in voices:
        d = os.path.join(out, folder); os.makedirs(d, exist_ok=True)
        for f in os.listdir(d):
            if f.endswith(".ogg") and f[:-4] not in clips: os.remove(os.path.join(d, f))
        for cid, text in clips.items():
            spoken = text
            # Without a tiny pause Kokoro reads "Team A leads" as the article "a".
            if lang == "en": spoken = re.sub(r"Team A (?=\w)", "Team A, ", text)
            if os.environ.get("FIX_ONLY") and spoken == text: continue
            text = spoken
            a, sr = k.create(text, voice=voice, speed=speed, lang=code)
            a = np.asarray(a, dtype=np.float32)
            nz = np.where(np.abs(a) > 0.01)[0]
            if len(nz): a = a[max(0, nz[0]-int(0.03*sr)): nz[-1]+int(0.08*sr)]
            a = a / (np.max(np.abs(a)) or 1.0) * 0.89
            with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as t: wav = t.name
            sf.write(wav, a, sr)
            # Courtside loudness: compress the speech, then bring the peaks back to -0.8 dBFS.
            # About +7 dB of average loudness compared with plain peak normalising.
            loud = wav + ".loud.wav"
            subprocess.run(["ffmpeg","-y","-loglevel","error","-i",wav,"-af",LOUD,loud],check=True)
            b, _ = sf.read(loud, dtype="float32")
            b = b / (np.max(np.abs(b)) or 1.0) * 0.912
            sf.write(loud, b, sr)
            subprocess.run(["ffmpeg","-y","-loglevel","error","-i",loud,"-ac","1","-ar","24000","-c:a","libvorbis","-q:a","4",os.path.join(d,cid+".ogg")],check=True)
            os.remove(wav); os.remove(loud)
        print(folder, "done", flush=True)
