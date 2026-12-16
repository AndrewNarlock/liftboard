"""Builds the narrated, captioned LiftBoard demo video (demo/liftboard-demo.mp4).

1. Narration: each scene's narration is a list of short phrases. Every phrase is spoken
   by Kokoro, a free open-source text-to-speech model, and a scene's phrases are joined
   into demo/narration/NN.wav. The start and end of each phrase are saved in
   demo/narration/index.json, and unchanged scenes are reused, so Kokoro only runs when
   the narration text changes.
2. Pictures: every scene is one picture drawn with Pillow, the phone screenshots on the
   left and a heading on the right. Each phrase is also drawn as a subtitle image.
3. Video: each scene lasts as long as its narration plus a short pause. ffmpeg encodes
   each scene with its subtitles burned in, each shown while its phrase is spoken, joins
   the scenes and adds the narration track. The same captions go into captions.srt and
   into the mp4 as a caption track that players can turn on and off. ffprobe then checks
   that the video is between 60 and 120 seconds.

Needs Python 3.9+, ffmpeg + ffprobe on PATH (or the FFMPEG / FFPROBE environment
variables), and:  pip install pillow numpy soundfile kokoro-onnx
The Kokoro model files (about 350 MB) are downloaded to demo/build/models on first use.

    python demo/make_demo.py
"""

import hashlib
import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = Path(__file__).resolve().parent
SCREENS = HERE / "screens"
BUILD = HERE / "build"
OUT = HERE / "liftboard-demo.mp4"
SRT = HERE / "captions.srt"
NARRATION = HERE / "narration"
MODELS = BUILD / "models"
MODEL_URL = "https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/"
VOICE, SPEED = "am_michael", 1.1
SAMPLE_RATE = 24000
LEAD_IN, TAIL = 0.45, 0.7      # silence before and after a scene's narration, in seconds
GAP_COMMA, GAP_STOP = 0.12, 0.3  # pause after a phrase ending in a comma / a full stop

FFMPEG = os.environ.get("FFMPEG", "ffmpeg")
FFPROBE = os.environ.get("FFPROBE", "ffprobe")

W, H, FPS = 1920, 1080, 30
FADE = 0.4
MIN_LEN, MAX_LEN = 60.0, 120.0
CAPTION_BOTTOM = 1010  # bottom edge of the subtitle box; taller captions grow upward

# Colors: the app's dark background and its competition plate colors.
BG = (14, 15, 19)
CARD = (27, 29, 36)
TEXT = (240, 241, 245)
MUTED = (150, 155, 168)
SQUAT = (47, 103, 224)
BENCH = (243, 184, 0)
DEADLIFT = (217, 41, 63)
GREEN = (52, 199, 120)

# ---------------------------------------------------------------- the script

# "lines" is the narration, one subtitle per phrase. "say" (when present) is how the
# narrator should pronounce each phrase, e.g. numbers spelled out.
SCENES = [
    {"kind": "title",
     "lines": ["This is LiftBoard,",
               "an app where you log lifts at real gyms and compete on each gym's leaderboard."]},
    {
        "shots": ["beta-map-dark", "beta-map-light"],
        "kicker": "THE MAP",
        "title": "It opens on a map of real gyms",
        "lines": ["The app opens on a map of real gyms near me,",
                  "pulled from OpenStreetMap,",
                  "in a dark or a light theme."],
        "accent": SQUAT,
    },
    {
        "shots": ["beta-board-squat"],
        "kicker": "LEADERBOARDS",
        "title": "Every gym has its own record boards",
        "lines": ["Tap a gym to see its record boards for squat, bench, deadlift and total.",
                  "Here I'm in first on squat at 405 lb."],
        "say": ["Tap a gym to see its record boards for squat, bench, deadlift and total.",
                "Here I'm in first on squat at four hundred and five pounds."],
        "accent": SQUAT,
    },
    {
        "shots": ["beta-board-light", "beta-board-deadlift", "beta-board-total"],
        "kicker": "BEAT THIS",
        "title": "Know exactly what it takes",
        "lines": ["The Beat this card shows exactly what lift takes first place,",
                  "and each board uses its plate color."],
        "accent": DEADLIFT,
    },
    {
        "shots": ["beta-lift-logged"],
        "kicker": "LOG A LIFT",
        "title": "Log a lift and watch your rank move",
        "lines": ["When I log a lift, the app tells me if I took the record,",
                  "and I can post it to everyone or just my followers."],
        "accent": GREEN,
    },
    {
        "shots": ["beta-feed", "beta-post"],
        "kicker": "FEED",
        "title": "A feed of records and posts",
        "lines": ["The feed shows records and posts from people I follow,",
                  "with likes, comments and a report button."],
        "accent": BENCH,
    },
    {
        "shots": ["beta-inbox"],
        "kicker": "INBOX",
        "title": "Find out when someone passes you",
        "lines": ["The inbox tells me when someone follows me, comments,",
                  "or passes me on a board."],
        "accent": DEADLIFT,
    },
    {
        "shots": ["beta-profile", "beta-find-lifters", "beta-settings"],
        "kicker": "PROFILES",
        "title": "Profiles, follows and privacy",
        "lines": ["Profiles show your best lifts with progress charts.",
                  "You can search for lifters and control who sees your lifts."],
        "accent": SQUAT,
    },
    {
        "shots": ["final-profile-level", "final-achievements"],
        "kicker": "LEVELS AND XP",
        "title": "Levels, XP and achievements",
        "lines": ["Logging, posting and following earn XP toward levels,",
                  "and there are more than 50 badges to unlock."],
        "say": ["Logging, posting and following earn X P toward levels,",
                "and there are more than fifty badges to unlock."],
        "accent": BENCH,
    },
    {
        "shots": ["final-strength-badges"],
        "kicker": "STRENGTH BADGES",
        "title": "Badges get flashier as you get stronger",
        "lines": ["Strength badges count the plates on each lift and get flashier at every tier."],
        "accent": DEADLIFT,
    },
    {
        "shots": ["final-routines", "final-new-routine"],
        "kicker": "WORKOUT TRACKER",
        "title": "A private workout tracker",
        "lines": ["There's also a private workout tracker,",
                  "where I build routines I can reuse."],
        "accent": GREEN,
    },
    {
        "shots": ["final-log-workout", "final-calendar"],
        "kicker": "WORKOUT TRACKER",
        "title": "Log it set by set",
        "lines": ["I log each set,",
                  "and every workout lands on a month calendar."],
        "accent": GREEN,
    },
    {
        "shots": ["map", "board", "beta-map-dark"],
        "labels": ["Before (Nov 27)", "Before (Nov 27)", "After (Dec 4)"],
        "kicker": "REDESIGN",
        "title": "Before and after the redesign",
        "lines": ["The first version felt clunky,",
                  "so Claude Design made three prototypes.",
                  "I picked the map first design,",
                  "and Claude Code built it."],
        "accent": SQUAT,
    },
    {"kind": "built",
     "lines": ["Claude Code built it in phases from a written plan.",
               "A Spring Boot API, PostgreSQL, and an Expo app,",
               "backed by 313 backend tests."],
     "say": ["Claude Code built it in phases from a written plan.",
             "A Spring Boot A P I, Postgres Q L, and an Expo app,",
             "backed by three hundred and thirteen backend tests."]},
    {"kind": "end",
     "lines": ["LiftBoard runs on my phone today.",
               "The Play Store and lift video verification come next.",
               "Thanks for watching."]},
]

BUILT_TILES = [
    ("313", "backend tests, including token theft, brute force and access to other users' data", SQUAT),
    ("1,000,000", "lifts and 100,000 lifters in a load test, with boards and feed still fast", BENCH),
    ("9 phases", "from a written plan and a CLAUDE.md, built one phase at a time with Claude Code", DEADLIFT),
    ("3 parts", "Java Spring Boot API, PostgreSQL with PostGIS, and an Expo (React Native) app", GREEN),
]

# ---------------------------------------------------------------- drawing helpers

FONT_CANDIDATES = {
    "bold": ["C:/Windows/Fonts/segoeuib.ttf", "/usr/share/fonts/opentype/inter/Inter-Bold.otf",
             "/System/Library/Fonts/Supplemental/Arial Bold.ttf",
             "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"],
    "semi": ["C:/Windows/Fonts/seguisb.ttf", "/usr/share/fonts/opentype/inter/Inter-SemiBold.otf",
             "/System/Library/Fonts/Supplemental/Arial Bold.ttf",
             "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"],
    "regular": ["C:/Windows/Fonts/segoeui.ttf", "/usr/share/fonts/opentype/inter/Inter-Regular.otf",
                "/System/Library/Fonts/Supplemental/Arial.ttf",
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"],
}


def font(weight, size):
    for path in FONT_CANDIDATES[weight]:
        if os.path.exists(path):
            return ImageFont.truetype(path, size)
    return ImageFont.load_default(size)


def wrap(draw, text, fnt, width):
    lines, line = [], ""
    for word in text.split():
        trial = f"{line} {word}".strip()
        if draw.textlength(trial, font=fnt) <= width:
            line = trial
        else:
            lines.append(line)
            line = word
    if line:
        lines.append(line)
    return lines


def draw_lines(draw, lines, fnt, x, y, fill, spacing):
    for line in lines:
        draw.text((x, y), line, font=fnt, fill=fill)
        y += spacing
    return y


def background():
    """Dark canvas with a soft glow so it doesn't look flat."""
    img = Image.new("RGB", (W, H), BG)
    glow = Image.new("RGB", (W // 4, H // 4), BG)
    g = ImageDraw.Draw(glow)
    g.ellipse((60, 40, 300, 240), fill=(24, 30, 48))
    glow = glow.filter(ImageFilter.GaussianBlur(40)).resize((W, H), Image.BILINEAR)
    return Image.blend(img, glow, 0.9)


def phone(name, height):
    """A screenshot with rounded corners, a thin frame and a drop shadow."""
    shot = Image.open(SCREENS / f"{name}.jpg").convert("RGB")
    width = round(shot.width * height / shot.height)
    shot = shot.resize((width, height), Image.LANCZOS)
    radius = round(height * 0.045)
    pad = 40
    layer = Image.new("RGBA", (width + pad * 2, height + pad * 2), (0, 0, 0, 0))
    shadow = Image.new("L", layer.size, 0)
    ImageDraw.Draw(shadow).rounded_rectangle(
        (pad, pad + 14, pad + width, pad + height + 14), radius, fill=170)
    layer.putalpha(shadow.filter(ImageFilter.GaussianBlur(18)))
    mask = Image.new("L", (width, height), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, width - 1, height - 1), radius, fill=255)
    layer.paste(shot, (pad, pad), mask)
    ImageDraw.Draw(layer).rounded_rectangle(
        (pad - 2, pad - 2, pad + width + 1, pad + height + 1), radius + 2,
        outline=(58, 62, 74), width=3)
    return layer, pad


def plate_dots(draw, x, y, r, gap):
    for color, letter in ((SQUAT, "S"), (BENCH, "B"), (DEADLIFT, "D")):
        draw.ellipse((x, y, x + 2 * r, y + 2 * r), fill=color)
        f = font("bold", round(r * 0.95))
        draw.text((x + r, y + r), letter, font=f, anchor="mm",
                  fill=(20, 20, 20) if color == BENCH else (255, 255, 255))
        x += 2 * r + gap


def footer(draw, index, total):
    f = font("regular", 22)
    draw.text((80, H - 52), "LiftBoard  ·  TCSS 490 Artifact 5 moonshot  ·  Andrew Narlock",
              font=f, fill=(110, 115, 128))
    # progress segments along the bottom right
    seg, gap = 26, 6
    x = W - 80 - total * seg - (total - 1) * gap
    for i in range(total):
        color = TEXT if i == index else (60, 64, 76)
        draw.rounded_rectangle((x, H - 42, x + seg, H - 36), 3, fill=color)
        x += seg + gap


def subtitle(text):
    """One narration phrase as a subtitle: white text on a dark pill, full frame width."""
    f = font("semi", 38)
    img = Image.new("RGBA", (W, 200), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    lines = wrap(draw, text, f, 1720)
    line_h = 52
    text_w = max(draw.textlength(line, font=f) for line in lines)
    box_h = line_h * len(lines) + 28
    top = 200 - box_h
    draw.rounded_rectangle((W // 2 - text_w / 2 - 34, top, W // 2 + text_w / 2 + 34, top + box_h),
                           22, fill=(0, 0, 0, 200))
    y = top + 14 + line_h // 2
    for line in lines:
        draw.text((W // 2, y), line, font=f, anchor="mm", fill=(255, 255, 255, 255))
        y += line_h
    return img


def caption_panel(draw, scene, x, y_center, width):
    kicker_f, title_f = font("bold", 30), font("bold", 76)
    title_lines = wrap(draw, scene["title"], title_f, width)
    height = 40 + 26 + len(title_lines) * 90
    y = y_center - height // 2
    draw.rounded_rectangle((x, y, x + 64, y + 10), 5, fill=scene["accent"])
    y += 40
    draw.text((x, y), scene["kicker"], font=kicker_f, fill=scene["accent"])
    y += 60
    draw_lines(draw, title_lines, title_f, x, y, TEXT, 90)


def draw_phone_scene(scene, index, total):
    img = background().convert("RGBA")
    n = len(scene["shots"])
    labels = scene.get("labels")
    area_left, area_right = 70, 1130
    area_top, area_bottom = 30, 880  # leaves room for the subtitles underneath
    label_h = 56 if labels else 0
    height = {1: 840, 2: 820, 3: 700}[n] - label_h
    phones = [phone(name, height) for name in scene["shots"]]
    widths = [p.width - 2 * pad for p, pad in phones]
    gap = 44 if n > 1 else 0
    total_w = sum(widths) + gap * (n - 1)
    x = area_left + (area_right - area_left - total_w) // 2
    top = area_top + (area_bottom - area_top - height - label_h) // 2
    draw = ImageDraw.Draw(img)
    for i, ((layer, pad), w) in enumerate(zip(phones, widths)):
        img.alpha_composite(layer, (x - pad, top - pad))
        if labels:
            f = font("semi", 28)
            color = GREEN if labels[i].startswith("After") else MUTED
            draw.text((x + w // 2, top + height + 34), labels[i], font=f, anchor="mm", fill=color)
        x += w + gap
    caption_panel(draw, scene, 1210, (area_top + area_bottom) // 2, 640)
    footer(draw, index, total)
    return img.convert("RGB")


def draw_title(index, total):
    img = background()
    draw = ImageDraw.Draw(img)
    plate_dots(draw, W // 2 - 150, 200, 42, 24)
    draw.text((W // 2, 420), "LiftBoard", font=font("bold", 150), anchor="mm", fill=TEXT)
    draw.text((W // 2, 540), "Lift at real gyms. Compete on each gym's leaderboard.",
              font=font("regular", 44), anchor="mm", fill=(205, 208, 216))
    draw.text((W // 2, 650), "A demo of my TCSS 490 Artifact 5 moonshot",
              font=font("semi", 32), anchor="mm", fill=MUTED)
    draw.text((W // 2, 700), "Andrew Narlock  ·  Screenshots from my Android phone, Dec 2026",
              font=font("regular", 30), anchor="mm", fill=MUTED)
    footer(draw, index, total)
    return img


def draw_built(index, total):
    img = background()
    draw = ImageDraw.Draw(img)
    x0 = 160
    draw.rounded_rectangle((x0, 70, x0 + 64, 80), 5, fill=GREEN)
    draw.text((x0, 105), "HOW IT WAS BUILT", font=font("bold", 28), fill=GREEN)
    draw.text((x0, 150), "Built with Claude Code, one phase at a time",
              font=font("bold", 64), fill=TEXT)
    tile_w, tile_h, gap = 780, 250, 36
    for i, (big, small, color) in enumerate(BUILT_TILES):
        tx = x0 + (i % 2) * (tile_w + gap)
        ty = 290 + (i // 2) * (tile_h + gap)
        draw.rounded_rectangle((tx, ty, tx + tile_w, ty + tile_h), 28, fill=CARD)
        draw.rounded_rectangle((tx, ty + 30, tx + 8, ty + tile_h - 30), 4, fill=color)
        draw.text((tx + 50, ty + 32), big, font=font("bold", 72), fill=color)
        lines = wrap(draw, small, font("regular", 32), tile_w - 100)
        draw_lines(draw, lines, font("regular", 32), tx + 50, ty + 128, (205, 208, 216), 44)
    footer(draw, index, total)
    return img


def draw_end(index, total):
    img = background()
    draw = ImageDraw.Draw(img)
    plate_dots(draw, W // 2 - 105, 150, 30, 18)
    draw.text((W // 2, 300), "Where LiftBoard is now", font=font("bold", 72), anchor="mm", fill=TEXT)
    lines = [
        "Finished and running on my phone as a development build.",
        "The Play Store and hosting need paid accounts, so that comes later.",
        "Next up after launch: lift videos to verify records, and Premium.",
    ]
    y = 410
    for line in lines:
        draw.text((W // 2, y), line, font=font("regular", 40), anchor="mm", fill=(205, 208, 216))
        y += 64
    draw.rounded_rectangle((W // 2 - 430, 640, W // 2 + 430, 730), 45, fill=CARD)
    draw.text((W // 2, 685), "github.com/AndrewNarlock/liftboard", font=font("semi", 40),
              anchor="mm", fill=TEXT)
    footer(draw, index, total)
    return img


def draw_scene(scene, index, total):
    kind = scene.get("kind", "phones")
    if kind == "title":
        return draw_title(index, total)
    if kind == "built":
        return draw_built(index, total)
    if kind == "end":
        return draw_end(index, total)
    return draw_phone_scene(scene, index, total)


# ---------------------------------------------------------------- narration

def spoken(scene):
    return scene.get("say", scene["lines"])


def kokoro():
    """Load Kokoro, downloading its model files the first time."""
    try:
        from kokoro_onnx import Kokoro
    except ImportError:
        raise SystemExit("The narration changed and needs Kokoro: pip install kokoro-onnx soundfile")
    import urllib.request
    MODELS.mkdir(parents=True, exist_ok=True)
    files = {}
    for name in ("kokoro-v1.0.onnx", "voices-v1.0.bin"):
        path = MODELS / name
        if not path.exists():
            print(f"downloading {name} ...")
            part = path.with_name(name + ".part")
            urllib.request.urlretrieve(MODEL_URL + name, part)
            part.replace(path)
        files[name] = str(path)
    return Kokoro(files["kokoro-v1.0.onnx"], files["voices-v1.0.bin"])


def trim_silence(audio, threshold=0.01):
    import numpy as np
    loud = np.flatnonzero(np.abs(audio) > threshold)
    if len(loud) == 0:
        return audio
    start = max(0, loud[0] - int(0.03 * SAMPLE_RATE))
    end = min(len(audio), loud[-1] + int(0.06 * SAMPLE_RATE))
    return audio[start:end]


def narrate():
    """Make demo/narration/NN.wav for each scene, one phrase at a time, reusing scenes
    whose narration hasn't changed. Returns, per scene, the (start, end) of each phrase."""
    import numpy as np
    import soundfile as sf

    NARRATION.mkdir(exist_ok=True)
    index_file = NARRATION / "index.json"
    index = json.loads(index_file.read_text()) if index_file.exists() else {}
    engine, spans = None, []
    for i, scene in enumerate(SCENES):
        phrases = spoken(scene)
        assert len(phrases) == len(scene["lines"]), f"scene {i + 1}: say and lines differ"
        wav = NARRATION / f"{i:02}.wav"
        key = hashlib.sha256(
            json.dumps([VOICE, SPEED, GAP_COMMA, GAP_STOP, phrases]).encode()).hexdigest()
        entry = index.get(wav.name)
        if not (wav.exists() and isinstance(entry, dict) and entry.get("key") == key):
            engine = engine or kokoro()
            parts, scene_spans, t = [], [], 0.0
            for k, phrase in enumerate(phrases):
                audio, rate = engine.create(phrase, voice=VOICE, speed=SPEED, lang="en-us")
                assert rate == SAMPLE_RATE
                audio = trim_silence(np.asarray(audio, dtype=np.float32))
                length = len(audio) / SAMPLE_RATE
                scene_spans.append([round(t, 3), round(t + length, 3)])
                parts.append(audio)
                t += length
                if k < len(phrases) - 1:
                    gap = GAP_COMMA if phrase.rstrip().endswith(",") else GAP_STOP
                    parts.append(np.zeros(int(gap * SAMPLE_RATE), dtype=np.float32))
                    t += gap
            sf.write(wav, np.concatenate(parts), SAMPLE_RATE, subtype="PCM_16")
            index[wav.name] = {"key": key, "phrases": scene_spans}
            print(f"  narrated scene {i + 1}")
        spans.append(index[wav.name]["phrases"])
    index_file.write_text(json.dumps(index, indent=1))
    return spans


def build_track(durations, out):
    """One WAV with each scene's narration placed LEAD_IN seconds into its scene."""
    import numpy as np
    import soundfile as sf

    total = sum(durations)
    track = np.zeros(int(round(total * SAMPLE_RATE)) + SAMPLE_RATE, dtype=np.float32)
    t = 0.0
    for i, d in enumerate(durations):
        audio, _ = sf.read(NARRATION / f"{i:02}.wav", dtype="float32")
        start = int(round((t + LEAD_IN) * SAMPLE_RATE))
        track[start:start + len(audio)] += audio
        t += d
    peak = float(np.abs(track).max()) or 1.0
    track *= min(1.0, 0.89 / peak)
    sf.write(out, track[: int(round(total * SAMPLE_RATE))], SAMPLE_RATE, subtype="PCM_16")


def caption_windows(spans, duration):
    """When each phrase's subtitle is on screen, in seconds from the start of its scene:
    from the moment the phrase starts until the next one starts (the last one stays up
    until the scene fades out)."""
    windows = []
    for k, (start, end) in enumerate(spans):
        on = LEAD_IN + start
        off = LEAD_IN + spans[k + 1][0] if k + 1 < len(spans) else duration - FADE
        windows.append((round(on, 3), round(off, 3)))
    return windows


# ---------------------------------------------------------------- encoding

def run(cmd):
    result = subprocess.run(cmd, capture_output=True, text=True)
    if result.returncode != 0:
        sys.stderr.write(result.stderr[-3000:])
        raise SystemExit(f"command failed: {' '.join(map(str, cmd[:3]))} ...")
    return result.stdout


def encode_scene(png, subs, windows, seconds, out):
    """The scene picture held for `seconds`, with each subtitle image overlaid during its
    window, fading in from and out to the background color."""
    tmp = out.with_name(out.stem + ".part.mp4")
    inputs = ["-framerate", str(FPS), "-i", str(png)]
    for sub in subs:
        inputs += ["-i", str(sub)]
    graph = [f"[0:v]loop=-1:1,trim=duration={seconds},setpts=N/{FPS}/TB[v0]"]
    for k, (on, off) in enumerate(windows):
        graph.append(f"[v{k}][{k + 1}:v]overlay=0:{CAPTION_BOTTOM - 200}:"
                     f"enable='between(t,{on},{off - 0.001})'[v{k + 1}]")
    graph.append(f"[v{len(windows)}]fade=t=in:st=0:d={FADE}:color=0x0E0F13,"
                 f"fade=t=out:st={seconds - FADE}:d={FADE}:color=0x0E0F13,format=yuv420p[out]")
    run([FFMPEG, "-y", "-v", "error", *inputs, "-filter_complex", ";".join(graph),
         "-map", "[out]", "-r", str(FPS), "-c:v", "libx264", "-crf", "18", "-preset", "veryfast",
         "-pix_fmt", "yuv420p", "-video_track_timescale", "15360", str(tmp)])
    tmp.replace(out)


def srt_time(t):
    ms = round(t * 1000)
    h, ms = divmod(ms, 3_600_000)
    m, ms = divmod(ms, 60_000)
    s, ms = divmod(ms, 1000)
    return f"{h:02}:{m:02}:{s:02},{ms:03}"


def probe_seconds(path):
    out = run([FFPROBE, "-v", "error", "-show_entries", "format=duration",
               "-of", "default=noprint_wrappers=1:nokey=1", str(path)])
    return float(out.strip())


def main():
    for tool in (FFMPEG, FFPROBE):
        if shutil.which(tool) is None:
            raise SystemExit(f"{tool} not found. Install ffmpeg and put it on PATH.")

    print("narration")
    spans = narrate()
    # each scene lasts as long as its narration plus a pause, rounded to whole frames
    durations = [round((LEAD_IN + s[-1][1] + TAIL) * FPS) / FPS for s in spans]
    planned = sum(durations)
    print(f"planned length {planned:.1f}s")
    if not MIN_LEN <= planned <= MAX_LEN:
        raise SystemExit(f"script is {planned:.1f}s; it must be between {MIN_LEN} and {MAX_LEN}s. "
                         "Shorten or lengthen the narration.")

    frames, subs_dir, clips = BUILD / "frames", BUILD / "subtitles", BUILD / "clips"
    for d in (frames, subs_dir, clips):
        d.mkdir(parents=True, exist_ok=True)

    total = len(SCENES)
    clip_paths, srt, t = [], [], 0.0
    for i, (scene, d) in enumerate(zip(SCENES, durations)):
        png = frames / f"{i:02}.png"
        draw_scene(scene, i, total).save(png)
        subs = []
        for k, line in enumerate(scene["lines"]):
            sub = subs_dir / f"{i:02}-{k}.png"
            subtitle(line).save(sub)
            subs.append(sub)
        windows = caption_windows(spans[i], d)
        clip = clips / f"{i:02}.mp4"
        encode_scene(png, subs, windows, d, clip)
        clip_paths.append(clip)
        for line, (on, off) in zip(scene["lines"], windows):
            srt.append(f"{len(srt) + 1}\n{srt_time(t + on)} --> {srt_time(t + off)}\n{line}\n")
        t += d
        print(f"scene {i + 1:2}/{total}  {d:5.2f}s  {scene.get('title', scene.get('kind'))}")
    SRT.write_text("\n".join(srt), encoding="utf-8")

    listing = BUILD / "clips.txt"
    listing.write_text("".join(f"file '{p.resolve().as_posix()}'\n" for p in clip_paths))
    silent = BUILD / "video.mp4"
    run([FFMPEG, "-y", "-v", "error", "-f", "concat", "-safe", "0", "-i", str(listing),
         "-c", "copy", str(silent)])
    track = BUILD / "narration.wav"
    build_track(durations, track)
    tmp = OUT.with_name(OUT.stem + ".part.mp4")
    run([FFMPEG, "-y", "-v", "error", "-i", str(silent), "-i", str(track), "-i", str(SRT),
         "-map", "0:v", "-map", "1:a", "-map", "2:s", "-c:v", "copy",
         "-af", "loudnorm=I=-16:TP=-1.5:LRA=11", "-ar", "48000", "-c:a", "aac", "-b:a", "160k",
         "-c:s", "mov_text", "-metadata:s:s:0", "language=eng",
         "-shortest", "-movflags", "+faststart", str(tmp)])
    tmp.replace(OUT)

    length = probe_seconds(OUT)
    size_mb = OUT.stat().st_size / 1e6
    print(f"\n{OUT.name}: {length:.2f} s, {size_mb:.1f} MB")
    if not MIN_LEN <= length <= MAX_LEN:
        raise SystemExit(f"FAIL: video is {length:.2f}s, outside {MIN_LEN}-{MAX_LEN}s")
    if size_mb >= 100:
        raise SystemExit("FAIL: video is over GitHub's 100 MB file limit")
    print("OK: length is within 60-120 s (checked with ffprobe)")


if __name__ == "__main__":
    main()
