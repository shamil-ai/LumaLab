#!/usr/bin/env python3
"""
Task 2: Generates 48 clean, 100% copyright-free, lossless HD PNG backgrounds
in app/src/main/assets/backgrounds/ across 4 categories:
  - Minimal_Studio   (12 items, 1440x1800)
  - Smooth_Gradients (12 items, 1440x1800)
  - Paper_Textures   (12 items, 1440x1800)
  - Abstract_Soft    (12 items, 1600x1600)
"""
import math
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

OUT_ROOT = "/data/data/com.termux/files/home/LumaLab/app/src/main/assets/backgrounds"
RNG = np.random.default_rng(20261220)


def to_uint8_dithered(arr_f32: np.ndarray) -> np.ndarray:
    """Triangular PDF dithering prevents any 8-bit gradient banding."""
    noise = (RNG.random(arr_f32.shape, dtype=np.float32) - RNG.random(arr_f32.shape, dtype=np.float32)) * 0.65
    return np.clip(arr_f32 + noise, 0.0, 255.0).astype(np.uint8)


def save_rgb_png(arr_u8: np.ndarray, path: str):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    Image.fromarray(arr_u8, mode="RGB").save(path, format="PNG", compress_level=6)


def make_minimal_studio():
    cat = os.path.join(OUT_ROOT, "Minimal_Studio")
    W, H = 1440, 1800
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    nx = (xx / (W - 1) - 0.5) * 2.0
    ny = (yy / (H - 1) - 0.5) * 2.0
    # Soft studio spotlight falloff
    r2 = (nx * nx * 0.85 + ny * ny * 0.65)[..., None]
    light = np.clip(1.0 - 0.12 * r2, 0.82, 1.04)

    palettes = [
        ("studio_matte_offwhite", (246, 244, 239)),
        ("studio_warm_cream", (245, 236, 220)),
        ("studio_soft_alabaster", (236, 237, 232)),
        ("studio_charcoal_matte", (34, 37, 44)),
        ("studio_deep_slate", (26, 34, 48)),
        ("studio_midnight_black", (18, 20, 26)),
        ("studio_soft_sage", (209, 220, 207)),
        ("studio_dusty_eucalyptus", (142, 164, 154)),
        ("studio_pastel_blush", (242, 221, 220)),
        ("studio_warm_taupe", (211, 198, 183)),
        ("studio_powder_blue", (214, 227, 238)),
        ("studio_terracotta_soft", (212, 148, 124)),
    ]
    for name, rgb in palettes:
        base = np.array(rgb, dtype=np.float32)[None, None, :] * light
        # Subtle micro matte grain
        grain = RNG.normal(0.0, 1.1, size=(H, W, 1)).astype(np.float32)
        save_rgb_png(to_uint8_dithered(base + grain), os.path.join(cat, f"{name}.png"))


def make_smooth_gradients():
    cat = os.path.join(OUT_ROOT, "Smooth_Gradients")
    W, H = 1440, 1800
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    u = xx / (W - 1)
    v = yy / (H - 1)

    specs = [
        ("grad_luxury_gold_navy", (15, 26, 52), (45, 58, 92), (196, 156, 78), 0.35, 0.85),
        ("grad_sunset_coral", (255, 134, 116), (249, 182, 134), (176, 72, 118), 0.25, 0.90),
        ("grad_emerald_teal", (10, 58, 56), (22, 112, 102), (132, 196, 174), 0.20, 0.80),
        ("grad_midnight_indigo", (14, 18, 44), (39, 44, 98), (94, 86, 168), 0.30, 0.85),
        ("grad_soft_rose", (250, 228, 230), (238, 196, 204), (206, 146, 166), 0.40, 0.70),
        ("grad_warm_sand", (250, 242, 228), (236, 214, 182), (202, 168, 128), 0.35, 0.75),
        ("grad_royal_plum_amber", (48, 22, 62), (112, 46, 94), (218, 136, 86), 0.25, 0.90),
        ("grad_ocean_deep", (12, 42, 74), (24, 96, 138), (98, 178, 204), 0.30, 0.80),
        ("grad_terracotta_peach", (184, 82, 62), (232, 146, 112), (248, 214, 186), 0.20, 0.85),
        ("grad_forest_sage", (28, 52, 40), (68, 104, 80), (176, 200, 176), 0.25, 0.80),
        ("grad_champagne_silk", (248, 241, 230), (232, 216, 196), (212, 188, 158), 0.45, 0.65),
        ("grad_obsidian_slate", (18, 20, 26), (40, 46, 58), (82, 92, 112), 0.30, 0.85),
    ]
    for name, c0, c1, c2, sx, sy in specs:
        t = np.clip(v * sy + u * sx - 0.12, 0.0, 1.0)
        # Smooth 3-stop cubic interpolation
        c0a = np.array(c0, dtype=np.float32)[None, None, :]
        c1a = np.array(c1, dtype=np.float32)[None, None, :]
        c2a = np.array(c2, dtype=np.float32)[None, None, :]
        t_lo = np.clip(t * 2.0, 0.0, 1.0)[..., None]
        t_hi = np.clip((t - 0.5) * 2.0, 0.0, 1.0)[..., None]
        lo_mask = (t < 0.5)[..., None]
        col = np.where(lo_mask, c0a * (1.0 - t_lo) + c1a * t_lo, c1a * (1.0 - t_hi) + c2a * t_hi)
        save_rgb_png(to_uint8_dithered(col), os.path.join(cat, f"{name}.png"))


def multi_scale_noise(h: int, w: int, weights=(0.55, 0.30, 0.15)) -> np.ndarray:
    """Generates natural multi-octave paper/canvas texture without visible tiling."""
    acc = np.zeros((h, w), dtype=np.float32)
    for scale, wt in zip((1, 4, 16), weights):
        sh, sw = max(4, h // scale), max(4, w // scale)
        n = RNG.normal(0.0, 1.0, size=(sh, sw)).astype(np.float32)
        if scale > 1:
            n_img = Image.fromarray(((n * 32.0) + 128.0).clip(0, 255).astype(np.uint8))
            n_up = np.array(n_img.resize((w, h), Image.Resampling.BICUBIC), dtype=np.float32)
            n = (n_up - 128.0) / 32.0
        acc += n * wt
    return acc


def make_paper_textures():
    cat = os.path.join(OUT_ROOT, "Paper_Textures")
    W, H = 1440, 1800
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    # Subtle woven linen pattern
    weave = (np.sin(xx * (math.pi / 3.0)) * 0.5 + np.sin(yy * (math.pi / 3.0)) * 0.5) * 1.4

    specs = [
        ("paper_natural_cream", (244, 238, 224), 4.2, False),
        ("paper_warm_parchment", (236, 222, 196), 5.0, False),
        ("paper_cotton_white", (247, 246, 242), 3.6, False),
        ("paper_kraft_light", (212, 186, 152), 5.4, False),
        ("paper_linen_ivory", (240, 234, 222), 3.2, True),
        ("paper_linen_slate", (56, 63, 76), 3.4, True),
        ("paper_stone_plaster", (226, 224, 218), 5.8, False),
        ("paper_oatmeal_speck", (234, 226, 212), 4.8, False),
        ("paper_coldpress_ivory", (245, 241, 232), 4.5, False),
        ("paper_charcoal_grain", (36, 39, 45), 3.8, False),
        ("paper_sage_matte", (212, 220, 208), 4.0, False),
        ("paper_blush_cardstock", (238, 218, 216), 3.8, False),
    ]
    for name, rgb, strength, use_weave in specs:
        oct_n = multi_scale_noise(H, W) * strength
        if use_weave:
            oct_n = oct_n + weave
        # Gentle edge warmth/vignette
        nx = (xx / (W - 1) - 0.5) * 2.0
        ny = (yy / (H - 1) - 0.5) * 2.0
        vig = np.clip(1.0 - 0.06 * (nx * nx + ny * ny), 0.88, 1.0)
        base = np.array(rgb, dtype=np.float32)[None, None, :] * vig[..., None] + oct_n[..., None]
        if "oatmeal" in name:
            # Tiny organic paper fiber specks
            speck = (RNG.random((H, W)) > 0.996).astype(np.float32) * (-26.0)
            base = base + speck[..., None]
        save_rgb_png(to_uint8_dithered(base), os.path.join(cat, f"{name}.png"))


def draw_islamic_watermark(base_rgb: tuple[int, int, int], line_rgb: tuple[int, int, int], S: int = 1600) -> np.ndarray:
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    nx = (xx / (S - 1) - 0.5) * 2.0
    ny = (yy / (S - 1) - 0.5) * 2.0
    vig = np.clip(1.0 - 0.14 * (nx * nx + ny * ny), 0.80, 1.04)
    arr = np.array(base_rgb, dtype=np.float32)[None, None, :] * vig[..., None]
    bg_img = Image.fromarray(to_uint8_dithered(arr), mode="RGB").convert("RGBA")

    overlay = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(overlay)
    step = 200
    col = (*line_rgb, 26)
    for cy in range(0, S + step, step):
        for cx in range(0, S + step, step):
            r = 76
            # Two rotated squares forming an 8-point octagram star
            pts1 = [(cx - r, cy - r), (cx + r, cy - r), (cx + r, cy + r), (cx - r, cy + r)]
            d.polygon(pts1, outline=col, width=2)
            r2 = int(r * math.sqrt(2))
            pts2 = [(cx, cy - r2), (cx + r2, cy), (cx, cy + r2), (cx - r2, cy)]
            d.polygon(pts2, outline=col, width=2)
            d.ellipse([cx - 32, cy - 32, cx + 32, cy + 32], outline=col, width=2)

    # Fade geometry softly toward edges
    alpha_mask = np.clip(1.0 - 0.65 * (nx * nx + ny * ny), 0.15, 1.0)
    ov_arr = np.array(overlay, dtype=np.float32)
    ov_arr[..., 3] *= alpha_mask
    merged = Image.alpha_composite(bg_img, Image.fromarray(ov_arr.astype(np.uint8), mode="RGBA")).convert("RGB")
    return np.array(merged)


def make_abstract_soft():
    cat = os.path.join(OUT_ROOT, "Abstract_Soft")
    S = 1600
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    u = xx / (S - 1)
    v = yy / (S - 1)

    # 1-4: Soft organic aurora/mesh blobs
    meshes = [
        ("soft_aurora_indigo", (16, 22, 48), [(0.25, 0.30, (72, 92, 198), 0.45), (0.78, 0.70, (148, 72, 168), 0.42)]),
        ("soft_aurora_emerald", (12, 34, 34), [(0.30, 0.25, (28, 128, 108), 0.48), (0.75, 0.78, (186, 152, 76), 0.35)]),
        ("soft_mesh_blush", (248, 238, 236), [(0.25, 0.28, (242, 194, 196), 0.55), (0.76, 0.74, (226, 212, 236), 0.50)]),
        ("soft_mesh_champagne", (246, 240, 228), [(0.28, 0.25, (236, 206, 166), 0.55), (0.75, 0.75, (224, 216, 202), 0.50)]),
    ]
    for name, base_c, blobs in meshes:
        canvas = np.broadcast_to(np.array(base_c, dtype=np.float32), (S, S, 3)).copy()
        for bx, by, bc, rad in blobs:
            dist2 = ((u - bx) ** 2 + (v - by) ** 2) / (rad * rad)
            w = np.exp(-dist2 * 1.4)[..., None]
            bc_arr = np.array(bc, dtype=np.float32)[None, None, :]
            canvas = canvas * (1.0 - w * 0.65) + bc_arr * (w * 0.65)
        save_rgb_png(to_uint8_dithered(canvas), os.path.join(cat, f"{name}.png"))

    # 5-7: Minimalist soft silk waves
    waves = [
        ("soft_silk_cream", (246, 241, 232), (228, 214, 194)),
        ("soft_silk_navy", (18, 26, 48), (38, 56, 98)),
        ("soft_silk_rose", (246, 226, 228), (226, 182, 192)),
    ]
    for name, c_bg, c_wv in waves:
        wave_field = 0.5 + 0.5 * np.sin((u * 3.2 + v * 2.1 + 0.35 * np.sin(v * 4.5)) * math.pi)
        wave_field = (wave_field ** 1.6)[..., None] * 0.45
        bg_a = np.array(c_bg, dtype=np.float32)[None, None, :]
        wv_a = np.array(c_wv, dtype=np.float32)[None, None, :]
        save_rgb_png(to_uint8_dithered(bg_a * (1.0 - wave_field) + wv_a * wave_field), os.path.join(cat, f"{name}.png"))

    # 8-9: Minimalist organic soft bokeh circles
    bokeh_specs = [
        ("soft_bokeh_warm_dark", (22, 20, 28), (236, 186, 98)),
        ("soft_bokeh_pastel_light", (244, 242, 246), (196, 210, 238)),
    ]
    for name, bg_c, dot_c in bokeh_specs:
        im = Image.new("RGBA", (S, S), (*bg_c, 255))
        ov = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        d = ImageDraw.Draw(ov)
        for _ in range(28):
            cx = int(RNG.integers(120, S - 120))
            cy = int(RNG.integers(120, S - 120))
            r = int(RNG.integers(70, 210))
            a = int(RNG.integers(12, 34))
            d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(*dot_c, a))
        ov = ov.filter(ImageFilter.GaussianBlur(radius=38))
        out = Image.alpha_composite(im, ov).convert("RGB")
        save_rgb_png(np.array(out), os.path.join(cat, f"{name}.png"))

    # 10-12: Subtle Islamic octagram watermark backgrounds (clean & low-contrast)
    save_rgb_png(draw_islamic_watermark((16, 52, 46), (218, 184, 102), S), os.path.join(cat, "islamic_watermark_emerald.png"))
    save_rgb_png(draw_islamic_watermark((18, 28, 56), (196, 172, 118), S), os.path.join(cat, "islamic_watermark_navy.png"))
    save_rgb_png(draw_islamic_watermark((245, 239, 226), (176, 146, 86), S), os.path.join(cat, "islamic_watermark_cream.png"))


if __name__ == "__main__":
    make_minimal_studio()
    make_smooth_gradients()
    make_paper_textures()
    make_abstract_soft()
    total = sum(len(os.listdir(os.path.join(OUT_ROOT, d))) for d in os.listdir(OUT_ROOT))
    print(f"Generated {total} clean copyright-free studio backgrounds!")
