#!/usr/bin/env python3
"""
Task 1 & Task 2:
- Segments all 17 600-DPI transparent PNG pages rendered from ALL TEXTS BUNDLE (1).ai.
- Isolates each design by component territory mask so adjacent designs never bleed in.
- Runs Task 1 alpha connected-component cleanup (removes tiny isolated specks touching
  outer 6px border with <1.5% foreground area while preserving all Malayalam/Arabic
  diacritics, dots, and stars).
- Re-crops tightly with 8px transparent padding and saves lossless optimized RGBA PNGs
  into app/src/main/assets/typography/<Subcategory>/<meaningful_prefix>_<NNN>.png.
"""
import ctypes
import os
import shutil
import numpy as np
from PIL import Image, ImageFilter

LIB_PATH = "/data/data/com.termux/files/home/.gemini/antigravity-cli/brain/1d5a7a57-6d97-4b79-9db6-a3114d498a0d/scratch/cc.so"
PAGES_600_DIR = "/data/data/com.termux/files/home/.gemini/antigravity-cli/brain/1d5a7a57-6d97-4b79-9db6-a3114d498a0d/scratch/pages_600"
OUT_ROOT = "/data/data/com.termux/files/home/LumaLab/app/src/main/assets/typography"

lib = ctypes.CDLL(LIB_PATH)
lib.label_cc.argtypes = [ctypes.c_void_p, ctypes.c_void_p, ctypes.c_int, ctypes.c_int]
lib.label_cc.restype = ctypes.c_int

SUBCATEGORIES = [
    "Islamic_Eid_Ramadan",
    "Islamic_Milad_Mawlid",
    "Festival_Onam_Vishu",
    "Festival_Christmas_Kerala",
    "Festival_Temple_Utsavam",
    "Wedding_Nikah",
    "Greetings_Wishes",
    "Inauguration_Events",
    "Tribute_Remembrance",
    "Sports_Tournament",
    "Social_Rally_Campaign",
    "Food_Cafe_Special",
]


def segment_page_boxes(im_alpha: Image.Image, page_num: int):
    k = 7 if page_num in (7, 13, 17) else 11
    sw, sh = im_alpha.width // 4, im_alpha.height // 4
    small = im_alpha.resize((sw, sh), Image.Resampling.BILINEAR)
    raw_mask = np.array(small) > 0
    s_arr = raw_mask.astype(np.uint8) * 255
    dil = Image.fromarray(s_arr).filter(ImageFilter.MaxFilter(k))
    d_arr = (np.array(dil) > 0).astype(np.uint8)

    labels = np.zeros((sh, sw), dtype=np.int32)
    n = lib.label_cc(d_arr.ctypes.data, labels.ctypes.data, sw, sh)
    if n <= 0:
        return [], labels, sw, sh

    ys, xs = np.nonzero(labels)
    labs = labels[ys, xs]
    raw_fg = raw_mask[ys, xs]
    raw_areas = np.bincount(labs, weights=raw_fg, minlength=n + 1)

    x0 = np.full(n + 1, sw, dtype=np.int32)
    y0 = np.full(n + 1, sh, dtype=np.int32)
    x1 = np.full(n + 1, -1, dtype=np.int32)
    y1 = np.full(n + 1, -1, dtype=np.int32)
    rys, rxs = ys[raw_fg], xs[raw_fg]
    rlabs = labs[raw_fg]
    np.minimum.at(x0, rlabs, rxs)
    np.minimum.at(y0, rlabs, rys)
    np.maximum.at(x1, rlabs, rxs)
    np.maximum.at(y1, rlabs, rys)

    boxes = [
        [int(x0[i]), int(y0[i]), int(x1[i]), int(y1[i]), int(raw_areas[i]), [i]]
        for i in range(1, n + 1)
        if raw_areas[i] > 5
    ]

    changed = True
    while changed:
        changed = False
        boxes.sort(key=lambda b: (b[1], b[0]))
        merged = [False] * len(boxes)
        new_boxes = []
        for i in range(len(boxes)):
            if merged[i]:
                continue
            ax0, ay0, ax1, ay1, aa, alabs = boxes[i]
            aw, ah = ax1 - ax0 + 1, ay1 - ay0 + 1
            for j in range(i + 1, len(boxes)):
                if merged[j]:
                    continue
                bx0, by0, bx1, by1, ba, blabs = boxes[j]
                if by0 - ay1 > 32:
                    break
                bw, bh = bx1 - bx0 + 1, by1 - by0 + 1
                h_ov = min(ax1, bx1) - max(ax0, bx0) + 1
                v_ov = min(ay1, by1) - max(ay0, by0) + 1
                v_gap = max(0, max(ay0, by0) - min(ay1, by1))
                h_gap = max(0, max(ax0, bx0) - min(ax1, bx1))
                do_merge = False
                if h_ov >= 0.45 * min(aw, bw) and v_gap <= 22:
                    if min(ah, bh) < 55 or (max(ay1, by1) - min(ay0, by0)) <= 165:
                        do_merge = True
                elif (min(aa, ba) < 350 or min(ah, bh) < 30) and h_ov > 0 and v_gap <= 26:
                    do_merge = True
                elif (min(aa, ba) < 300 or min(aw, bw) < 30) and v_ov >= 0.25 * min(ah, bh) and h_gap <= 14:
                    do_merge = True
                if do_merge:
                    ax0 = min(ax0, bx0)
                    ay0 = min(ay0, by0)
                    ax1 = max(ax1, bx1)
                    ay1 = max(ay1, by1)
                    aw, ah = ax1 - ax0 + 1, ay1 - ay0 + 1
                    aa += ba
                    alabs.extend(blabs)
                    merged[j] = True
                    changed = True
            new_boxes.append([ax0, ay0, ax1, ay1, aa, alabs])
        boxes = new_boxes

    boxes = [b for b in boxes if b[4] >= 40]

    # Split any double-column wide merge (>480px in 4x space)
    split_boxes = []
    next_label_id = n + 100
    for b in boxes:
        bx0, by0, bx1, by1, ba, blabs = b
        bw = bx1 - bx0 + 1
        if bw > 480:
            sub_mask = np.isin(labels[by0 : by1 + 1, bx0 : bx1 + 1], blabs) & raw_mask[by0 : by1 + 1, bx0 : bx1 + 1]
            col_proj = sub_mask.sum(axis=0)
            mid_l = int(bw * 0.30)
            mid_r = int(bw * 0.70)
            split_rel = mid_l + int(np.argmin(col_proj[mid_l:mid_r]))
            split_x = bx0 + split_rel
            lpatch = labels[by0 : by1 + 1, split_x : bx1 + 1]
            rmatch = np.isin(lpatch, blabs)
            lpatch[rmatch] = next_label_id
            left_ys, left_xs = np.nonzero(np.isin(labels[by0 : by1 + 1, bx0:split_x], blabs) & raw_mask[by0 : by1 + 1, bx0:split_x])
            right_ys, right_xs = np.nonzero((lpatch == next_label_id) & raw_mask[by0 : by1 + 1, split_x : bx1 + 1])
            if len(left_xs) > 30 and len(right_xs) > 30:
                split_boxes.append([
                    bx0 + int(left_xs.min()), by0 + int(left_ys.min()),
                    bx0 + int(left_xs.max()), by0 + int(left_ys.max()),
                    int(len(left_xs)), list(blabs)
                ])
                split_boxes.append([
                    split_x + int(right_xs.min()), by0 + int(right_ys.min()),
                    split_x + int(right_xs.max()), by0 + int(right_ys.max()),
                    int(len(right_xs)), [next_label_id]
                ])
                next_label_id += 1
                continue
        split_boxes.append(b)

    # Clean row-first reading order
    split_boxes.sort(key=lambda b: (b[1] + b[3]) / 2.0)
    rows = []
    for b in split_boxes:
        cy = (b[1] + b[3]) / 2.0
        placed = False
        for r in rows:
            rcy = sum((x[1] + x[3]) / 2.0 for x in r) / len(r)
            if abs(cy - rcy) < 75:
                r.append(b)
                placed = True
                break
        if not placed:
            rows.append([b])
    ordered = []
    for r in rows:
        r.sort(key=lambda b: (b[0] + b[2]) / 2.0)
        ordered.extend(r)

    return ordered, labels, sw, sh


def classify_item(page: int, idx_1based: int):
    """Exact page + index mapping verified visually across all 17 pages."""
    if page == 1:
        return "Islamic_Eid_Ramadan", "eid_ramadan"
    if page == 2:
        if idx_1based <= 8:
            return "Islamic_Eid_Ramadan", "eid_mubarak"
        if idx_1based in (30, 31):
            return "Social_Rally_Campaign", "yuvajana_rally"
        return "Islamic_Milad_Mawlid", "milad_mawlid"
    if page == 3:
        return "Islamic_Milad_Mawlid", "milad_nabi"
    if page == 4:
        if idx_1based <= 30:
            return ("Festival_Onam_Vishu", "onam_wishes") if idx_1based <= 19 else ("Festival_Onam_Vishu", "vishu_wishes")
        return "Festival_Christmas_Kerala", "christmas_wishes"
    if page == 5:
        if idx_1based <= 7:
            return "Festival_Temple_Utsavam", "sreekrishna_jayanthi"
        if idx_1based <= 10:
            return "Greetings_Wishes", "new_year_wishes"
        if idx_1based <= 18:
            return "Festival_Christmas_Kerala", "christmas_wishes"
        if idx_1based <= 28:
            return "Festival_Christmas_Kerala", "kerala_piravi"
        return "Inauguration_Events", "udghatanam"
    if page == 6:
        if idx_1based <= 23:
            return "Inauguration_Events", "udghatanam"
        return "Greetings_Wishes", "abhinandanam"
    if page == 7:
        return "Greetings_Wishes", "abhivadyam_wishes"
    if page == 8:
        if idx_1based <= 2:
            return "Greetings_Wishes", "wishes_award"
        if idx_1based <= 21:
            return "Wedding_Nikah", "wedding_wishes"
        return "Tribute_Remembrance", "tribute_smrithi"
    if page == 9:
        if idx_1based in (1, 2, 28):
            return "Tribute_Remembrance", "anusmaranam"
        return "Inauguration_Events", "sammelanam"
    if page == 10:
        if idx_1based <= 11:
            return "Inauguration_Events", "sammelanam"
        return "Festival_Temple_Utsavam", "utsavam_fest"
    if page == 11:
        if idx_1based <= 10:
            return "Festival_Temple_Utsavam", "utsavam_pooram"
        if idx_1based == 43:
            return "Festival_Onam_Vishu", "onam_nilavu"
        return "Inauguration_Events", "kalotsavam_fest"
    if page == 12:
        return "Inauguration_Events", "varshikam_event"
    if page == 13:
        if idx_1based == 6:
            return "Social_Rally_Campaign", "save_india_rally"
        if idx_1based in (36, 38, 39, 40):
            return "Tribute_Remembrance", "smrithi_ormayil"
        if idx_1based >= 41:
            return "Greetings_Wishes", "sneham_nandi"
        return "Inauguration_Events", "sahithyotsav_fest"
    if page == 14:
        if idx_1based <= 10:
            return "Greetings_Wishes", "hridayapoorvam_nandi"
        if idx_1based <= 36:
            return "Sports_Tournament", "sports_tournament"
        return "Social_Rally_Campaign", "rally_march"
    if page == 15:
        return "Social_Rally_Campaign", "rally_march"
    if page == 16:
        return "Social_Rally_Campaign", "campaign_sangamam"
    if page == 17:
        if idx_1based <= 11:
            return "Social_Rally_Campaign", "dharna_padayathra"
        return "Food_Cafe_Special", "food_cafe_special"
    return "Greetings_Wishes", "typography"


def clean_cropped_design(rgba_crop: np.ndarray) -> tuple[np.ndarray, int]:
    """
    Task 1 connected-component cleanup:
    Removes tiny isolated stray fragments touching the outer 6px border with <1.5%
    of total foreground area (while preserving Malayalam/Arabic diacritics and dots).
    Re-crops tightly with 8px transparent padding.
    """
    alpha = rgba_crop[..., 3]
    fg_mask = (alpha > 0).astype(np.uint8)
    total_fg = int(fg_mask.sum())
    if total_fg == 0:
        return rgba_crop, 0

    h, w = fg_mask.shape
    labels = np.zeros((h, w), dtype=np.int32)
    n = lib.label_cc(fg_mask.ctypes.data, labels.ctypes.data, w, h)
    if n <= 1:
        ys, xs = np.nonzero(alpha > 0)
        y0, y1 = int(ys.min()), int(ys.max()) + 1
        x0, x1 = int(xs.min()), int(xs.max()) + 1
        cropped = rgba_crop[y0:y1, x0:x1]
        out = np.zeros((cropped.shape[0] + 16, cropped.shape[1] + 16, 4), dtype=np.uint8)
        out[8 : 8 + cropped.shape[0], 8 : 8 + cropped.shape[1]] = cropped
        return out, 0

    ys, xs = np.nonzero(labels)
    labs = labels[ys, xs]
    areas = np.bincount(labs, minlength=n + 1)

    lx0 = np.full(n + 1, w, dtype=np.int32)
    ly0 = np.full(n + 1, h, dtype=np.int32)
    lx1 = np.full(n + 1, -1, dtype=np.int32)
    ly1 = np.full(n + 1, -1, dtype=np.int32)
    np.minimum.at(lx0, labs, xs)
    np.minimum.at(ly0, labs, ys)
    np.maximum.at(lx1, labs, xs)
    np.maximum.at(ly1, labs, ys)

    major = [i for i in range(1, n + 1) if areas[i] >= 0.015 * total_fg]
    if not major:
        major = [int(np.argmax(areas[1:]) + 1)]
    mx0 = min(int(lx0[i]) for i in major)
    my0 = min(int(ly0[i]) for i in major)
    mx1 = max(int(lx1[i]) for i in major)
    my1 = max(int(ly1[i]) for i in major)

    removed = 0
    for i in range(1, n + 1):
        area = int(areas[i])
        if area <= 0 or area >= 0.015 * total_fg:
            continue
        touches_border = (
            lx0[i] < 6 or ly0[i] < 6 or lx1[i] >= w - 6 or ly1[i] >= h - 6
        )
        if not touches_border:
            continue
        gap_to_major = max(
            0,
            max(mx0 - int(lx1[i]), int(lx0[i]) - mx1, my0 - int(ly1[i]), int(ly0[i]) - my1),
        )
        if gap_to_major >= 18 or area < 0.0015 * total_fg:
            rgba_crop[labels == i] = 0
            removed += 1

    ys2, xs2 = np.nonzero(rgba_crop[..., 3] > 0)
    if len(ys2) == 0:
        return rgba_crop, removed
    y0, y1 = int(ys2.min()), int(ys2.max()) + 1
    x0, x1 = int(xs2.min()), int(xs2.max()) + 1
    cropped = rgba_crop[y0:y1, x0:x1]
    out = np.zeros((cropped.shape[0] + 16, cropped.shape[1] + 16, 4), dtype=np.uint8)
    out[8 : 8 + cropped.shape[0], 8 : 8 + cropped.shape[1]] = cropped
    return out, removed


def main():
    if os.path.exists(OUT_ROOT):
        shutil.rmtree(OUT_ROOT)
    for sub in SUBCATEGORIES:
        os.makedirs(os.path.join(OUT_ROOT, sub), exist_ok=True)

    prefix_counters = {}
    total_saved = 0
    total_specks_removed = 0

    for p in range(1, 18):
        page_path = os.path.join(PAGES_600_DIR, f"page-{p:02d}.png")
        im = Image.open(page_path).convert("RGBA")
        im_arr = np.array(im)
        alpha = im.getchannel("A")
        boxes, labels_4x, sw, sh = segment_page_boxes(alpha, p)

        design_map_4x = np.zeros((sh, sw), dtype=np.int32)
        for idx, b in enumerate(boxes, start=1):
            design_map_4x[np.isin(labels_4x, b[5])] = idx

        for idx, (x0, y0, x1, y1, area, _) in enumerate(boxes, start=1):
            px0 = max(0, x0 * 4 - 8)
            py0 = max(0, y0 * 4 - 8)
            px1 = min(im.width, (x1 + 1) * 4 + 8)
            py1 = min(im.height, (y1 + 1) * 4 + 8)

            crop_rgba = im_arr[py0:py1, px0:px1].copy()
            m4_y0 = max(0, py0 // 4)
            m4_y1 = min(sh, (py1 + 3) // 4)
            m4_x0 = max(0, px0 // 4)
            m4_x1 = min(sw, (px1 + 3) // 4)
            sub_map = design_map_4x[m4_y0:m4_y1, m4_x0:m4_x1]
            other_mask_4x = ((sub_map != 0) & (sub_map != idx)).astype(np.uint8) * 255
            if other_mask_4x.any():
                other_pil = Image.fromarray(other_mask_4x).resize(
                    (crop_rgba.shape[1], crop_rgba.shape[0]), Image.Resampling.NEAREST
                )
                other_hi = np.array(other_pil) > 0
                crop_rgba[other_hi] = 0

            cleaned_rgba, specks = clean_cropped_design(crop_rgba)
            total_specks_removed += specks

            subcat, prefix = classify_item(p, idx)
            ckey = (subcat, prefix)
            prefix_counters[ckey] = prefix_counters.get(ckey, 0) + 1
            seq = prefix_counters[ckey]
            fname = f"{prefix}_{seq:03d}.png"
            out_path = os.path.join(OUT_ROOT, subcat, fname)
            Image.fromarray(cleaned_rgba, mode="RGBA").save(out_path, format="PNG", optimize=True)
            total_saved += 1
        print(f"Page {p:2d}: extracted {len(boxes):2d} crisp 600-DPI PNGs")

    print(f"\nDONE! Total extracted: {total_saved}, total edge specks cleaned: {total_specks_removed}")
    for sub in SUBCATEGORIES:
        cnt = len(os.listdir(os.path.join(OUT_ROOT, sub)))
        print(f"  {sub:28s}: {cnt}")


if __name__ == "__main__":
    main()
