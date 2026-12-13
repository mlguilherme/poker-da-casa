#!/usr/bin/env python3
"""Ícone do Poker da Casa: duas cartas (A♠ K♥) e fichas douradas sobre feltro verde."""
import math
import os
from PIL import Image, ImageDraw, ImageFont

APP = os.path.dirname(os.path.abspath(__file__))
S = 1024
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"


def make_card(rank, suit, color):
    w, h = 400, 560
    card = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(card)
    d.rounded_rectangle((8, 8, w - 8, h - 8), 48, fill=(255, 252, 244, 255),
                        outline=(190, 180, 160, 255), width=4)
    big = ImageFont.truetype(FONT, 230)
    small = ImageFont.truetype(FONT, 96)
    d.text((w / 2, h / 2 - 40), rank, font=big, fill=color + (255,), anchor="mm")
    d.text((w / 2, h / 2 + 150), suit, font=ImageFont.truetype(FONT, 170),
           fill=color + (255,), anchor="mm")
    d.text((62, 66), rank, font=small, fill=color + (255,), anchor="mm")
    d.text((62, 150), suit, font=ImageFont.truetype(FONT, 80), fill=color + (255,), anchor="mm")
    return card


def chip(d, cx, cy, r, color):
    d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=color + (255,),
              outline=(255, 255, 255, 255), width=10)
    for k in range(8):
        a = k * math.pi / 4
        x1, y1 = cx + math.cos(a) * r * 0.78, cy + math.sin(a) * r * 0.78
        x2, y2 = cx + math.cos(a) * r * 0.97, cy + math.sin(a) * r * 0.97
        d.line([(x1, y1), (x2, y2)], fill=(255, 255, 255, 255), width=16)
    d.ellipse((cx - r * 0.55, cy - r * 0.55, cx + r * 0.55, cy + r * 0.55),
              outline=(255, 255, 255, 220), width=6)


def build():
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    for y in range(S):  # feltro verde com gradiente
        t = y / S
        d.line([(0, y), (S, y)], fill=(int(8 + 10 * t), int(62 + 34 * t), int(44 + 22 * t), 255))
    d.ellipse((60, 60, S - 60, S - 60), outline=(255, 201, 77, 90), width=8)
    # cartas em leque
    ace = make_card("A", "♠", (20, 28, 48)).rotate(14, resample=Image.BICUBIC, expand=True)
    king = make_card("K", "♥", (198, 32, 48)).rotate(-14, resample=Image.BICUBIC, expand=True)
    img.alpha_composite(king, (S // 2 - 60, 150))
    img.alpha_composite(ace, (S // 2 - ace.width + 60, 150))
    d = ImageDraw.Draw(img)
    chip(d, 300, 830, 105, (198, 32, 48))
    chip(d, 512, 865, 115, (240, 176, 0))
    chip(d, 724, 830, 105, (30, 100, 190))

    os.makedirs(os.path.join(APP, "assets"), exist_ok=True)
    img.save(os.path.join(APP, "assets", "icon_source.png"))
    sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for name, size in sizes.items():
        folder = os.path.join(APP, "res", "mipmap-" + name)
        os.makedirs(folder, exist_ok=True)
        img.resize((size, size), Image.LANCZOS).save(os.path.join(folder, "ic_launcher.png"))
    folder = os.path.join(APP, "res", "mipmap-xxxhdpi")
    img.resize((432, 432), Image.LANCZOS).save(os.path.join(folder, "ic_launcher_foreground.png"))
    print("ícone gerado")


if __name__ == "__main__":
    build()
