#!/usr/bin/env python3
"""Drives the showcase film clients (devclient/src/film, ShowFilm) from outside.

    show.py run SCRIPT.txt        runs a clip script
    show.py a "tap 480 300"       one command to Alice (b for Bob), prints the reply
    show.py shot a OUT.png        a picture of Alice's screen

A script is one command per line. A line starts with "a:" or "b:" (which client), or is one of
    rec NAME a|b|ab     start recording those screens to FILM_OUT/NAME-a.mp4 / NAME-b.mp4
    stop                stop recording
    sleep SECONDS
    both: COMMAND       the command to both clients at once
Lines for one client wait for it to finish; "a&:" sends without waiting (the next line runs at once).
"""
import os
import socket
import subprocess
import sys
import time

OUT = os.environ.get("FILM_OUT", "film-out")
PORTS = {"a": 7701, "b": 7702}
DISPLAYS = {"a": os.environ.get("FILM_DISPLAY_A", ":91"), "b": os.environ.get("FILM_DISPLAY_B", ":92")}
SIZE = os.environ.get("FILM_SIZE", "960x540")
socks = {}
pending = {"a": 0, "b": 0}


def conn(who):
    if who not in socks:
        s = socket.create_connection(("127.0.0.1", PORTS[who]))
        socks[who] = (s, s.makefile("r", encoding="utf-8"))
    return socks[who]


def send(who, command):
    if command == "reset":
        # Back to the game with the phone on its home screen: closing the home screen is what
        # takes the phone in hand home too.
        for step in ("reset!", "home", "wait 3", "close", "wait 3"):
            send(who, step)
        return
    s, _ = conn(who)
    s.sendall((command + "\n").encode("utf-8"))
    pending[who] += 1


def drain(who):
    last = "ok"
    while pending[who] > 0:
        last = conn(who)[1].readline().strip()
        pending[who] -= 1
        if last.startswith("error"):
            print(f"  {who}: {last}", file=sys.stderr)
    return last


def shot(who, path):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "x11grab", "-draw_mouse", "0", "-video_size", SIZE,
                    "-i", DISPLAYS[who], "-frames:v", "1", path], check=True)


recorders = []


def record(name, who):
    os.makedirs(OUT, exist_ok=True)
    for w in who:
        path = os.path.join(OUT, f"{name}-{w}.mp4")
        recorders.append(subprocess.Popen(
            ["ffmpeg", "-y", "-loglevel", "error", "-f", "x11grab", "-framerate", "30", "-draw_mouse", "0",
             "-video_size", SIZE, "-i", DISPLAYS[w], "-c:v", "libx264", "-preset", "ultrafast", "-crf", "10",
             "-pix_fmt", "yuv444p", path], stdin=subprocess.PIPE))


def stop():
    for r in recorders:
        try:
            r.stdin.write(b"q")
            r.stdin.flush()
            r.wait(20)
        except Exception:
            r.kill()
    recorders.clear()


def run(path):
    start = time.time()
    for raw in open(path, encoding="utf-8"):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("rec "):
            _, name, who = line.split()
            record(name, who)
            start = time.time()
        elif line == "stop":
            drain("a") if "a" in socks else None
            drain("b") if "b" in socks else None
            stop()
        elif line.startswith("sleep "):
            time.sleep(float(line.split()[1]))
        elif line.startswith("mark"):
            print(f"mark {line[5:]} {time.time() - start:.1f}")
        elif line.startswith("both:"):
            send("a", line[5:].strip())
            send("b", line[5:].strip())
            drain("a")
            drain("b")
        elif line[:3] in ("a&:", "b&:"):
            send(line[0], line[3:].strip())
        elif line[:2] in ("a:", "b:"):
            send(line[0], line[2:].strip())
            drain(line[0])
        else:
            raise SystemExit(f"Bad line: {line}")
    for w in list(socks):
        drain(w)
    stop()


if __name__ == "__main__":
    if sys.argv[1] == "run":
        run(sys.argv[2])
    elif sys.argv[1] == "shot":
        shot(sys.argv[2], sys.argv[3])
    else:
        for command in sys.argv[2:]:
            send(sys.argv[1], command)
            print(drain(sys.argv[1]))
