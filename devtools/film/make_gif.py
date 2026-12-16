#!/usr/bin/env python3
"""Turns a film recording into a looping GIF for the mod pages.

    make_gif.py IN.mp4 OUT.gif [--width 480] [--fps 15] [--keep 0.5-9,12-15] [--speed 1.0]
                [--crop W:H:X:Y]

--keep lists the parts of the recording to keep, in seconds; they are joined in order.
--crop cuts a part of the picture out first (in the recording's pixels).
"""
import argparse
import os
import subprocess


def main():
    p = argparse.ArgumentParser()
    p.add_argument("input")
    p.add_argument("output")
    p.add_argument("--width", type=int, default=480)
    p.add_argument("--fps", type=int, default=15)
    p.add_argument("--keep", default="")
    p.add_argument("--speed", type=float, default=1.0)
    p.add_argument("--crop", default="")
    a = p.parse_args()

    pre = []
    if a.crop:
        pre.append(f"crop={a.crop}")
    parts = [tuple(float(x) for x in seg.split("-")) for seg in a.keep.split(",") if seg]
    graph = []
    if parts:
        for i, (start, end) in enumerate(parts):
            chain = [f"trim=start={start}:end={end}", "setpts=PTS-STARTPTS"] + pre
            graph.append(f"[0:v]{','.join(chain)}[p{i}]")
        graph.append("".join(f"[p{i}]" for i in range(len(parts))) + f"concat=n={len(parts)}:v=1:a=0[cut]")
        src = "[cut]"
    else:
        graph.append(f"[0:v]{','.join(pre) or 'null'}[cut]")
        src = "[cut]"
    tail = [f"setpts=PTS/{a.speed}", f"fps={a.fps}", f"scale={a.width}:-1:flags=lanczos"]
    graph.append(f"{src}{','.join(tail)},split[a][b]")
    graph.append("[a]palettegen=max_colors=192:stats_mode=diff[pal]")
    graph.append("[b][pal]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", a.input, "-filter_complex", ";".join(graph),
                    "-loop", "0", a.output], check=True)
    size = os.path.getsize(a.output) / 1e6
    print(f"{a.output}: {size:.1f} MB")


if __name__ == "__main__":
    main()
