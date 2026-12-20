#!/usr/bin/env python3
"""
Upgrades crisp geometric frames, dividers, halftones, and patterns in
app/src/main/assets/pro_stickers/ to 2048x2048 (and 2048x320 for dividers)
with supersampled anti-aliasing so borders and lines never pixelate on zoom.
"""
import math
import os
import numpy as np
from PIL import Image, ImageDraw

PRO_ROOT = "/data/data/com.termux/files/home/LumaLab/app/src/main/assets/pro_stickers"

FRAME_COLORS = {
    "black": (18, 18, 22),
    "gold": (218, 172, 62),
    "white": (255, 255, 255),
}

HALFTONE_COLORS = {
    "black": (18, 18, 22),
    "gold": (218, 165, 32),
    "white": (255, 255, 255),
}

PATTERN_COLORS = {
    "black": (0, 0, 0),
    "white": (255, 255, 255),
}


def save_2x_supersampled(img_4k: Image.Image, target_size: tuple[int, int], out_path: str):
    out = img_4k.resize(target_size, Image.Resampling.LANCZOS)
    out.save(out_path, format="PNG", optimize=True)


def build_frames():
    frames_dir = os.path.join(PRO_ROOT, "ELEMENTS_FRAMES")
    S = 4096  # 2x supersample -> 2048
    for cname, rgb in FRAME_COLORS.items():
        # 1. frame_thin: margin 96 (48@1024), width 24 (6@1024 -> 12@2048 -> 24@4096)
        im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        m = 192
        d.rectangle([m, m, S - 1 - m, S - 1 - m], outline=(*rgb, 245), width=24)
        save_2x_supersampled(im, (2048, 2048), os.path.join(frames_dir, f"frame_thin_{cname}.png"))

        # 2. frame_rounded: margin 208 (52@1024), width 32 (8@1024), radius 200 (50@1024)
        im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        m = 208
        d.rounded_rectangle([m, m, S - 1 - m, S - 1 - m], radius=220, outline=(*rgb, 245), width=32)
        save_2x_supersampled(im, (2048, 2048), os.path.join(frames_dir, f"frame_rounded_{cname}.png"))

        # 3. frame_double: outer margin 168 width 28, inner margin 256 width 14
        im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        d.rectangle([168, 168, S - 1 - 168, S - 1 - 168], outline=(*rgb, 235), width=28)
        d.rectangle([256, 256, S - 1 - 256, S - 1 - 256], outline=(*rgb, 210), width=14)
        save_2x_supersampled(im, (2048, 2048), os.path.join(frames_dir, f"frame_double_{cname}.png"))

        # 4. frame_corners: L-shaped brackets at 4 corners, margin 212, arm 560, width 32
        im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        m = 212
        arm = 560
        w = 32
        col = (*rgb, 245)
        # Top-left
        d.rectangle([m, m, m + arm, m + w], fill=col)
        d.rectangle([m, m, m + w, m + arm], fill=col)
        # Top-right
        d.rectangle([S - m - arm, m, S - m, m + w], fill=col)
        d.rectangle([S - m - w, m, S - m, m + arm], fill=col)
        # Bottom-left
        d.rectangle([m, S - m - w, m + arm, S - m], fill=col)
        d.rectangle([m, S - m - arm, m + w, S - m], fill=col)
        # Bottom-right
        d.rectangle([S - m - arm, S - m - w, S - m, S - m], fill=col)
        d.rectangle([S - m - w, S - m - arm, S - m, S - m], fill=col)
        save_2x_supersampled(im, (2048, 2048), os.path.join(frames_dir, f"frame_corners_{cname}.png"))


def build_dividers():
    div_dir = os.path.join(PRO_ROOT, "ELEMENTS_DIVIDERS")
    W, H = 4096, 640
    cy = H // 2
    for cname, rgb in FRAME_COLORS.items():
        im = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        col = (*rgb, 245)
        # Left & right horizontal bars
        d.rectangle([192, cy - 10, W // 2 - 168, cy + 10], fill=col)
        d.rectangle([W // 2 + 168, cy - 10, W - 192, cy + 10], fill=col)
        # Center diamond
        r = 88
        cx = W // 2
        d.polygon([(cx, cy - r), (cx + r, cy), (cx, cy + r), (cx - r, cy)], fill=col)
        save_2x_supersampled(im, (2048, 320), os.path.join(div_dir, f"divider_diamond_{cname}.png"))


def build_halftones():
    ht_dir = os.path.join(PRO_ROOT, "LIGHT_HALFTONE")
    S = 2048
    step = 64  # 32x32 grid
    for cname, rgb in HALFTONE_COLORS.items():
        # 1. halftone_bottom
        im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        for y in range(step // 2, S, step):
            t = max(0.0, (y / S - 0.35) / 0.65)
            if t <= 0.02:
                continue
            r = (step * 0.44) * (t ** 0.85)
            alpha = int(235 * min(1.0, t * 1.15))
            col = (*rgb, alpha)
            row_idx = y // step
            x_off = (step // 2) if (row_idx % 2 == 1) else 0
            for x in range(step // 2 + x_off, S, step):
                d.ellipse([x - r, y - r, x + r, y + r], fill=col)
        im.save(os.path.join(ht_dir, f"halftone_bottom_{cname}.png"), format="PNG", optimize=True)

        # 2. halftone_radial
        im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        cx, cy = S / 2.0, S / 2.0
        max_dist = S * 0.44
        for y in range(step // 2, S, step):
            for x in range(step // 2, S, step):
                dist = math.hypot(x - cx, y - cy)
                t = max(0.0, 1.0 - dist / max_dist)
                if t <= 0.04:
                    continue
                r = (step * 0.43) * (t ** 0.9)
                alpha = int(235 * min(1.0, t * 1.25))
                d.ellipse([x - r, y - r, x + r, y + r], fill=(*rgb, alpha))
        im.save(os.path.join(ht_dir, f"halftone_radial_{cname}.png"), format="PNG", optimize=True)


def build_patterns():
    pat_dir = os.path.join(PRO_ROOT, "LIGHT_PATTERNS")
    S = 2048
    for cname, rgb in PATTERN_COLORS.items():
        # 1. diagonal_stripes (45 deg crisp anti-aliased stripes)
        yy, xx = np.mgrid[0:S, 0:S]
        # Period 64px, stripe width ~14px
        phase = ((xx + yy) % 64).astype(np.float32)
        dist = np.minimum(np.abs(phase - 32.0), 64.0 - np.abs(phase - 32.0))
        coverage = np.clip((8.0 - dist) * 1.2, 0.0, 1.0)
        arr = np.zeros((S, S, 4), dtype=np.uint8)
        arr[..., 0] = rgb[0]
        arr[..., 1] = rgb[1]
        arr[..., 2] = rgb[2]
        arr[..., 3] = (coverage * 72.0).astype(np.uint8)
        Image.fromarray(arr, mode="RGBA").save(
            os.path.join(pat_dir, f"diagonal_stripes_{cname}.png"), format="PNG", optimize=True
        )

        # 2. dot_grid
        im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        step = 64
        r = 7.0
        col = (*rgb, 145)
        for y in range(step // 2, S, step):
            for x in range(step // 2, S, step):
                d.ellipse([x - r, y - r, x + r, y + r], fill=col)
        im.save(os.path.join(pat_dir, f"dot_grid_{cname}.png"), format="PNG", optimize=True)


def remove_empty_dirs():
    for entry in os.listdir(PRO_ROOT):
        p = os.path.join(PRO_ROOT, entry)
        if os.path.isdir(p) and not os.listdir(p):
            os.rmdir(p)


if __name__ == "__main__":
    remove_empty_dirs()
    build_frames()
    build_dividers()
    build_halftones()
    build_patterns()
    print("Upgraded frames, dividers, halftones, and patterns to 2048px!")
