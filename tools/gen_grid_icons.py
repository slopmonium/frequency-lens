"""Generates the grid icons the lens draws on GregTech faces that carry an Ender Item/Fluid Link.

Usage: python3 tools/gen_grid_icons.py [output_dir]

Each icon is a white 16x16 glyph with a dark outline. The game tints the white with the link's channel
colour, and the dark outline keeps light channels (white, yellow) readable on pale machine casings.
"""
import os
import sys

from PIL import Image

OUT = sys.argv[1] if len(sys.argv) > 1 else "src/main/resources/assets/frequencylens/textures/misc"

# '#' = glyph (tinted), '.' = inner detail left dark, ' ' = clear. The outline is added around '#'.
ITEM_LINK = [
    "                ",
    "                ",
    "  ############  ",
    "  #..........#  ",
    "  ############  ",
    "  ############  ",
    "  ####....####  ",
    "  ####....####  ",
    "  ############  ",
    "  ############  ",
    "  ############  ",
    "  ############  ",
    "  ############  ",
    "                ",
    "                ",
    "                ",
]

FLUID_LINK = [
    "                ",
    "       ##       ",
    "      ####      ",
    "      ####      ",
    "     ######     ",
    "    ########    ",
    "    ########    ",
    "   ##########   ",
    "   #.########   ",
    "   #.########   ",
    "   #..#######   ",
    "    #..######   ",
    "    ########    ",
    "     ######     ",
    "                ",
    "                ",
]

GLYPH = (255, 255, 255, 255)
DARK = (28, 20, 40, 255)


def render(rows):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    filled = {(x, y) for y, row in enumerate(rows) for x, c in enumerate(row) if c != " "}
    for y in range(16):
        for x in range(16):
            if (x, y) in filled:
                px[x, y] = GLYPH if rows[y][x] == "#" else DARK
            elif any((x + dx, y + dy) in filled for dx in (-1, 0, 1) for dy in (-1, 0, 1)):
                px[x, y] = DARK
    return img


os.makedirs(OUT, exist_ok=True)
render(ITEM_LINK).save(os.path.join(OUT, "grid_item_link.png"))
render(FLUID_LINK).save(os.path.join(OUT, "grid_fluid_link.png"))
