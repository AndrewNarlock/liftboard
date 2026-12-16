# Demo video

`liftboard-demo.mp4` is a narrated, captioned demo of LiftBoard (about 1:09) for the TCSS 490 Artifact 5
demo video. It is made by `make_demo.py`, which Claude wrote and ran.

What the script does:

1. **Narration.** Each scene's narration (the `SCENES` list at the top of the script) is a
   list of short phrases. Kokoro, a free open-source text-to-speech model (voice
   `am_michael`), speaks each phrase, and a scene's phrases are joined into
   `narration/NN.wav`. When each phrase starts and ends is saved in `narration/index.json`.
   Scenes that haven't changed are reused, so Kokoro only runs when the narration changes.
2. **Pictures.** Each scene is drawn with Pillow: phone screenshots from `screens/` on the left
   and a heading on the right. Each phrase is drawn as a subtitle.
3. **Video.** Each scene lasts as long as its narration plus a short pause. ffmpeg burns in
   each subtitle while its phrase is spoken, joins the scenes and adds the narration. The
   same captions are written to `captions.srt` and added to the mp4 as a caption track
   players can turn on and off. `ffprobe` checks the length, and the script fails if the
   video is under 60 or over 90 seconds (the assignment allows up to 120).

## Run it

Needs Python 3.9+ and ffmpeg (with ffprobe) on PATH.

```bash
pip install pillow numpy soundfile kokoro-onnx
python demo/make_demo.py
```

If you change a narration line, Kokoro downloads its model files (about 350 MB) to
`demo/build/models` the first time. Intermediate files go in `demo/build/`, which git ignores.
