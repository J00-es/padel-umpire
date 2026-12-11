import json, sys, os, subprocess, numpy as np, soundfile as sf
from kokoro_onnx import Kokoro
clips = json.load(open(sys.argv[1])); out = sys.argv[2]
k = Kokoro("model/model.onnx", "model/voices.npz")
for voice, folder, speed in [("bm_george","george",0.9),("bf_emma","emma",0.92)]:
    d = os.path.join(out, folder); os.makedirs(d, exist_ok=True)
    for cid, text in clips.items():
        a, sr = k.create(text, voice=voice, speed=speed, lang="en-gb")
        a = np.asarray(a, dtype=np.float32)
        nz = np.where(np.abs(a) > 0.01)[0]
        if len(nz): a = a[max(0, nz[0]-int(0.03*sr)): nz[-1]+int(0.08*sr)]
        peak = np.max(np.abs(a)) or 1.0
        a = a / peak * 0.89
        wav = f"/tmp/claude-0/s/456790441928/scratchpad/tts/tmp.wav"
        sf.write(wav, a, sr)
        subprocess.run(["ffmpeg","-y","-loglevel","error","-i",wav,"-ac","1","-ar","24000","-c:a","libvorbis","-q:a","4",os.path.join(d,cid+".ogg")],check=True)
    print(folder, "done", flush=True)
