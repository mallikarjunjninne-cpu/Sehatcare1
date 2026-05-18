from __future__ import annotations

import os
from pathlib import Path

from PIL import Image, ImageDraw


BG = (0x0E, 0xA5, 0xA4, 0xFF)      # teal
HEART = (0xE1, 0x1D, 0x48, 0xFF)   # red/pink
WHITE = (0xFF, 0xFF, 0xFF, 0xFF)


def draw_heart_with_cross(img: Image.Image, *, round_mask: bool) -> None:
    w, h = img.size
    d = ImageDraw.Draw(img)

    if round_mask:
        # Transparent corners, filled circle background
        d.ellipse((0, 0, w - 1, h - 1), fill=BG)
    else:
        d.rectangle((0, 0, w, h), fill=BG)

    # Heart (simple geometric construction: two circles + triangle)
    cx = w * 0.5
    top_y = h * 0.37
    r = w * 0.16
    left = (cx - r * 0.9, top_y)
    right = (cx + r * 0.9, top_y)

    # Two lobes
    d.ellipse((left[0] - r, left[1] - r, left[0] + r, left[1] + r), fill=HEART)
    d.ellipse((right[0] - r, right[1] - r, right[0] + r, right[1] + r), fill=HEART)

    # Bottom triangle
    bottom = (cx, top_y + r * 2.6)
    d.polygon(
        [
            (cx - r * 2.2, top_y + r * 0.2),
            (cx + r * 2.2, top_y + r * 0.2),
            bottom,
        ],
        fill=HEART,
    )

    # Medical cross overlay
    cross_size = w * 0.26
    bar = cross_size * 0.28
    cross_cy = h * 0.52
    x0 = cx - cross_size / 2
    x1 = cx + cross_size / 2
    y0 = cross_cy - bar / 2
    y1 = cross_cy + bar / 2
    # Horizontal bar
    d.rounded_rectangle((x0, y0, x1, y1), radius=bar / 2, fill=WHITE)
    # Vertical bar
    vx0 = cx - bar / 2
    vx1 = cx + bar / 2
    vy0 = cross_cy - cross_size / 2
    vy1 = cross_cy + cross_size / 2
    d.rounded_rectangle((vx0, vy0, vx1, vy1), radius=bar / 2, fill=WHITE)


def render_icon(size: int, *, round_mask: bool) -> Image.Image:
    scale = 4  # oversample for smoother edges, then downscale
    img = Image.new("RGBA", (size * scale, size * scale), (0, 0, 0, 0))
    draw_heart_with_cross(img, round_mask=round_mask)
    img = img.resize((size, size), Image.Resampling.LANCZOS)
    return img


def main() -> int:
    repo_root = Path(__file__).resolve().parents[1]
    res_dir = repo_root / "app" / "src" / "main" / "res"

    targets = [
        ("mipmap-mdpi", 48),
        ("mipmap-hdpi", 72),
        ("mipmap-xhdpi", 96),
        ("mipmap-xxhdpi", 144),
        ("mipmap-xxxhdpi", 192),
    ]

    for folder, size in targets:
        out_dir = res_dir / folder
        if not out_dir.exists():
            raise RuntimeError(f"Missing resource folder: {out_dir}")

        square = render_icon(size, round_mask=False)
        rnd = render_icon(size, round_mask=True)

        square_path = out_dir / "ic_launcher.webp"
        round_path = out_dir / "ic_launcher_round.webp"

        square.save(square_path, "WEBP", quality=95, method=6)
        rnd.save(round_path, "WEBP", quality=95, method=6)

        print(f"Wrote {square_path} and {round_path}")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())

