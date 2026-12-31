import os
import random
import subprocess
import zipfile

from reportlab.lib.pagesizes import A4
from reportlab.pdfgen import canvas

BASE = "app/src/androidTest/assets"
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"


def path(*parts):
    out = os.path.join(BASE, *parts)
    os.makedirs(os.path.dirname(out), exist_ok=True)
    return out


def ffmpeg(*args):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", *args], check=True)


def moving(seed, size, seconds):
    return f"gradients=s={size}:r=24:d={seconds}:n=6:speed=0.012:seed={seed}"


def clock():
    return f"drawtext=fontfile={FONT}:text='%{{pts\\:hms}}':fontsize=h/14:fontcolor=white@0.8:x=(w-tw)/2:y=h/2-th/2"


def video(name, seed, size, seconds, *extra):
    ffmpeg("-f", "lavfi", "-i", moving(seed, size, seconds) + "," + clock(), "-f", "lavfi", "-i",
           f"sine=frequency=220:duration={seconds}", *extra, "-pix_fmt", "yuv420p", "-shortest", path("media", "Videos", name))


def srt(seconds, words):
    out = []
    for i in range(0, seconds, 4):
        out.append(f"{i // 4 + 1}\n00:{i // 60:02}:{i % 60:02},200 --> 00:{(i + 3) // 60:02}:{(i + 3) % 60:02},900\n{words} {i // 4 + 1}.\nIt has two lines.\n")
    return "\n".join(out)


H264 = ["-c:v", "libx264", "-preset", "veryfast", "-g", "48", "-b:v", "1500k", "-maxrate", "2000k", "-bufsize", "3000k", "-c:a", "aac", "-ar", "44100"]
video("Beach walk.mp4", 11, "854x480", 120, *H264, "-movflags", "+faststart")
open(path("media", "Videos", "Beach walk.srt"), "w").write(srt(120, "This is subtitle number"))
video("Portrait clip.mp4", 5, "480x854", 30, *H264)
video("Old recording.wmv", 8, "640x480", 12, "-c:v", "wmv2", "-b:v", "800k", "-c:a", "wmav2")
for code, words in (("en", "English words"), ("de", "Deutsche Worte")):
    open(f"/tmp/{code}.srt", "w").write(srt(40, words))
ffmpeg("-f", "lavfi", "-i", moving(21, "854x480", 40) + "," + clock(), "-f", "lavfi", "-i", "sine=frequency=330:duration=40",
       "-f", "lavfi", "-i", "sine=frequency=440:duration=40", "-i", "/tmp/en.srt", "-i", "/tmp/de.srt", "-map", "0:v", "-map", "1:a",
       "-map", "2:a", "-map", "3", "-map", "4", *H264, "-c:s", "srt", "-pix_fmt", "yuv420p", "-metadata:s:a:0", "language=eng",
       "-metadata:s:a:1", "language=deu", "-metadata:s:s:0", "language=eng", "-metadata:s:s:1", "language=deu",
       path("media", "Videos", "City at night.mkv"))

for i in range(1, 25):
    size = ("2400x1600", "1600x2400", "2000x2000")[i % 3]
    ffmpeg("-f", "lavfi", "-i", f"gradients=s={size}:n={2 + i % 6}:seed={i * 7}:type={('linear', 'radial', 'circular', 'spiral')[i % 4]}",
           "-frames:v", "1", "-q:v", "4", path("media", "Pictures", f"Picture {i:02}.jpg"))

songs = [("Morning light.mp3", 90, 262), ("Quiet street.flac", 40, 330), ("Rain.mp3", 50, 392), ("Slow train.m4a", 45, 294)]
for i, (name, seconds, tone) in enumerate(songs):
    stem = name.rsplit(".", 1)[0]
    cover = path("thumbs", name + ".jpg")
    ffmpeg("-f", "lavfi", "-i", f"gradients=s=800x800:n=4:seed={i + 40}:type=radial", "-frames:v", "1", cover)
    art = ["-i", cover, "-map", "0:a", "-map", "1:v", "-c:v", "copy", "-disposition:v", "attached_pic"]
    ffmpeg("-f", "lavfi", "-i", f"sine=frequency={tone}:duration={seconds}", *art, "-metadata", f"title={stem}", "-metadata",
           "artist=The Sample Band", path("media", "Music", name))
ffmpeg("-f", "lavfi", "-i", "sine=frequency=500:duration=30", path("media", "Music", "Voice note.ogg"))

for name in ("Beach walk.mp4", "Portrait clip.mp4", "City at night.mkv", "Old recording.wmv"):
    ffmpeg("-ss", "4", "-i", path("media", "Videos", name), "-frames:v", "1", path("thumbs", name + ".jpg"))


def pdf(name, pages, secret=None):
    page = canvas.Canvas(path("media", "Documents", name), pagesize=A4, encrypt=secret)
    for number in range(1, pages + 1):
        page.setFont("Helvetica-Bold", 26)
        page.drawString(60, 760, f"Chapter {number}")
        page.setFont("Helvetica", 11)
        for line in range(42):
            page.drawString(60, 720 - line * 15, f"Line {line + 1} of chapter {number}. The quick brown fox jumps over the lazy dog and rests.")
        page.showPage()
    page.save()


pdf("Guide.pdf", 14)
pdf("Secret.pdf", 2, "open sesame")
ffmpeg("-f", "lavfi", "-i", f"color=white:s=720x1018,drawtext=fontfile={FONT}:text='Chapter 1':fontsize=44:x=70:y=80",
       "-frames:v", "1", path("thumbs", "Guide.pdf.jpg"))
ffmpeg("-f", "lavfi", "-i", "color=white:s=960x640,drawgrid=w=160:h=40:t=2:c=gray@0.6", "-frames:v", "1", path("thumbs", "Budget.xlsx.jpg"))
open(path("media", "Documents", "Notes.txt"), "w").write("\n\n".join(
    f"{i}. Remember to water the plants, call the garage and pick up the parcel. The key is under the green pot next to the door."
    for i in range(1, 30)))
with open(path("media", "Documents", "Server.log"), "w") as log:
    for i in range(30000):
        log.write(f"2026-12-31 12:{i // 60 % 60:02}:{i % 60:02} INFO  worker-{i % 8} finished job {i} in {i * 37 % 900} ms, everything is fine and the queue is empty"
                  + (" needle" if i % 9000 == 6500 else "") + "\n")
open(path("media", "Documents", "Prices.csv"), "w").write("Name,Price\nTea,3\nCoffee,4\n")

mixed = "Mixed"
for source, target in (("Videos/Beach walk.mp4", "Beach walk.mp4"), ("Music/Morning light.mp3", "Morning light.mp3"), ("Music/Rain.mp3", "Rain.mp3"),
                       ("Pictures/Picture 03.jpg", "Garden.jpg"), ("Pictures/Picture 05.jpg", "Harbour.jpg"), ("Documents/Notes.txt", "Notes.txt")):
    open(path("media", mixed, target), "wb").write(open(path("media", *source.split("/")), "rb").read())
random.seed(4)
open(path("media", mixed, "Setup.exe"), "wb").write(random.randbytes(300_000))
open(path("media", mixed, "Budget.xlsx"), "wb").write(random.randbytes(48_000))
with zipfile.ZipFile(path("media", mixed, "Big archive.zip"), "w") as out:
    out.writestr("data.bin", random.randbytes(24 << 20))
open(path("media", mixed, "Old things", "List.txt"), "w").write("One\nTwo\n")
