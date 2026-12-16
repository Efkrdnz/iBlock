#!/usr/bin/env python3
"""Puts two film recordings side by side (two players' screens), lined up in time.

    side_by_side.py LEFT.mp4 LEFT.log RIGHT.mp4 RIGHT.log OUT.mp4

Each client prints "FILM recording <id> at <epoch ms>" when it starts recording (the id is the
video's file name); the later
start is the common zero, and the earlier recording is cut to match. The result is as long
as the shorter of the two after that.
"""
import os
import re
import subprocess
import sys


def started(log, clip):
    with open(log, errors="replace") as f:
        for line in f:
            m = re.search(r"FILM recording " + re.escape(clip) + r" at (\d+)", line)
            if m:
                return int(m.group(1))
    raise SystemExit(f"no recording start in {log}")


def main():
    left, left_log, right, right_log, out = sys.argv[1:6]
    clip = lambda path: os.path.splitext(os.path.basename(path))[0]
    a, b = started(left_log, clip(left)), started(right_log, clip(right))
    zero = max(a, b)
    skip_left = (zero - a) / 1000
    skip_right = (zero - b) / 1000
    graph = (f"[0:v]trim=start={skip_left},setpts=PTS-STARTPTS[l];"
             f"[1:v]trim=start={skip_right},setpts=PTS-STARTPTS[r];"
             "[l][r]hstack=inputs=2:shortest=1,drawbox=x=iw/2-1:y=0:w=2:h=ih:color=black:t=fill")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", left, "-i", right,
                    "-filter_complex", graph, "-c:v", "libx264", "-preset", "fast", "-crf", "12",
                    "-pix_fmt", "yuv444p", out], check=True)
    print(f"{out}: left skips {skip_left:.2f} s, right skips {skip_right:.2f} s")


if __name__ == "__main__":
    main()
