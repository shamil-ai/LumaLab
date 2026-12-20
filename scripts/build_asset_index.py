#!/usr/bin/env python3
"""
Task 6 build-prep script:
1. Generates lightweight 180px max-side WebP thumbnails (lossy q=80 with alpha)
   for every asset in typography/, stickers/, pro_stickers/, and backgrounds/
   inside app/src/main/assets/asset_thumbs/ mirroring the relative path.
2. Generates a single pre-built app/src/main/assets/asset_index.json listing all items
   with id, tab (typography, stickers, pro, backgrounds), category, title, thumbPath, fullPath.
"""
import json
import os
import shutil
from PIL import Image

ASSETS_DIR = "/data/data/com.termux/files/home/LumaLab/app/src/main/assets"
THUMBS_DIR = os.path.join(ASSETS_DIR, "asset_thumbs")
INDEX_PATH = os.path.join(ASSETS_DIR, "asset_index.json")

IMAGE_EXTS = (".png", ".webp", ".jpg", ".jpeg", ".svg")

CATEGORY_DISPLAY_MAP = {
    # Typography
    "Islamic_Eid_Ramadan": "Islamic Eid & Ramadan",
    "Islamic_Milad_Mawlid": "Islamic Milad & Mawlid",
    "Festival_Onam_Vishu": "Onam & Vishu",
    "Festival_Christmas_Kerala": "Christmas & Kerala Piravi",
    "Festival_Temple_Utsavam": "Temple & Utsavam",
    "Wedding_Nikah": "Wedding & Nikah",
    "Greetings_Wishes": "Greetings & Wishes",
    "Inauguration_Events": "Inauguration & Events",
    "Tribute_Remembrance": "Tribute & Remembrance",
    "Sports_Tournament": "Sports & Tournament",
    "Social_Rally_Campaign": "Social Rally & Campaign",
    "Food_Cafe_Special": "Food & Cafe Special",
    # Pro Stickers
    "LIGHT_GRADIENTS": "Gradients",
    "LIGHT_GLOW": "Glow",
    "LIGHT_LENS_FLARE": "Lens Flare",
    "LIGHT_LIGHT_LEAKS": "Light Leaks",
    "LIGHT_BOKEH": "Bokeh",
    "LIGHT_SPARKLES": "Sparkles",
    "LIGHT_PARTICLES": "Particles",
    "LIGHT_HALFTONE": "Halftone",
    "LIGHT_PATTERNS": "Patterns",
    "ELEMENTS_FRAMES": "Frames",
    "ELEMENTS_DIVIDERS": "Dividers",
    # Backgrounds
    "Minimal_Studio": "Minimal Studio",
    "Smooth_Gradients": "Smooth Gradients",
    "Paper_Textures": "Paper Textures",
    "Abstract_Soft": "Abstract Soft",
    # Stickers
    "A2": "Calligraphy Stickers",
}


def clean_category(tab: str, rel_parts: list[str]) -> str:
    if len(rel_parts) >= 3:
        folder = rel_parts[1]
        if folder in CATEGORY_DISPLAY_MAP:
            return CATEGORY_DISPLAY_MAP[folder]
        return (
            folder.replace("LIGHT_", "")
            .replace("ELEMENTS_", "")
            .replace("Malayalam_", "")
            .replace("_", " ")
            .strip()
            .title()
        )
    return "General"


def clean_title(filename: str) -> str:
    stem = os.path.splitext(filename)[0]
    return stem.replace("_", " ").strip().title()


def make_thumb(src_path: str, dst_webp_path: str):
    if src_path.lower().endswith(".svg"):
        return
    os.makedirs(os.path.dirname(dst_webp_path), exist_ok=True)
    with Image.open(src_path) as im:
        rgba = im.convert("RGBA")
        w, h = rgba.size
        max_side = max(w, h)
        if max_side > 180:
            scale = 180.0 / max_side
            nw = max(1, int(round(w * scale)))
            nh = max(1, int(round(h * scale)))
            rgba = rgba.resize((nw, nh), Image.Resampling.LANCZOS)
        rgba.save(dst_webp_path, format="WEBP", quality=80, method=4, exact=False)


def collect_folder(root_folder: str, tab: str) -> list[dict]:
    root_abs = os.path.join(ASSETS_DIR, root_folder)
    if not os.path.isdir(root_abs):
        return []
    items = []
    for dirpath, dirnames, filenames in os.walk(root_abs):
        dirnames.sort()
        for fname in sorted(filenames):
            if not fname.lower().endswith(IMAGE_EXTS):
                continue
            if fname.lower().startswith("thumb"):
                continue
            src_abs = os.path.join(dirpath, fname)
            rel = os.path.relpath(src_abs, ASSETS_DIR).replace(os.sep, "/")
            parts = rel.split("/")
            thumb_rel = os.path.splitext(rel)[0] + ".webp"
            thumb_abs = os.path.join(THUMBS_DIR, thumb_rel)
            make_thumb(src_abs, thumb_abs)
            thumb_asset = (
                f"asset:{rel}"
                if fname.lower().endswith(".svg")
                else f"asset:asset_thumbs/{thumb_rel}"
            )
            items.append({
                "id": rel,
                "tab": tab,
                "category": clean_category(tab, parts),
                "title": clean_title(fname),
                "thumbPath": thumb_asset,
                "fullPath": f"asset:{rel}",
            })
    return items


def main():
    if os.path.exists(THUMBS_DIR):
        shutil.rmtree(THUMBS_DIR)
    os.makedirs(THUMBS_DIR, exist_ok=True)

    all_items = []
    for folder, tab in [
        ("typography", "typography"),
        ("stickers", "stickers"),
        ("pro_stickers", "pro"),
        ("backgrounds", "backgrounds"),
    ]:
        collected = collect_folder(folder, tab)
        print(f"Indexed {tab:12s} ({folder}): {len(collected)} items")
        all_items.extend(collected)

    payload = {
        "version": 2,
        "count": len(all_items),
        "items": all_items,
    }
    with open(INDEX_PATH, "w", encoding="utf-8") as f:
        json.dump(payload, f, separators=(",", ":"), ensure_ascii=False)

    print(f"Wrote {INDEX_PATH} ({os.path.getsize(INDEX_PATH) // 1024} KB, {len(all_items)} total items)")


if __name__ == "__main__":
    main()
