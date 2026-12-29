"""Generates the Multiblock Lens item texture: the Frequency Lens's shape in steel, with blocks in the glass.

Usage: python3 tools/gen_multiblock_lens_icon.py [output_dir]
"""
import sys

from PIL import Image

OUT = sys.argv[1] if len(sys.argv) > 1 else "src/main/resources/assets/frequencylens/textures/item"

# '.' clear, 'o' outline, 'S'/'s' steel ring light/dark, 'g' glass, 'w' glint, 'B'/'b' block light/dark,
# 'R'/'r' the wrong block, 'H'/'h' handle light/dark
ROWS = [
    "................",
    ".......oooo.....",
    ".....ooSSSSoo...",
    "....oSswggggsSo.",
    "...oSgwgggggsSo.",
    "...oSwBBgRRggSo.",
    "..oSggBbgRrggsSo",
    "..oSggggggggggSo",
    "..oSggBBgBBggsSo",
    "...oSgBbgBbgsSo.",
    "...osSgggggsSso.",
    "..ohosSssssSsoo.",
    ".oHhhooooooo....",
    "oHhho...........",
    "ohho............",
    ".oo.............",
]
COLOURS = {
    "o": (27, 24, 38), "S": (196, 208, 222), "s": (112, 126, 146), "g": (30, 44, 74), "w": (226, 240, 255),
    "B": (120, 235, 215), "b": (58, 150, 148), "R": (255, 104, 88), "r": (176, 44, 48),
    "H": (110, 120, 138), "h": (70, 78, 96),
}

image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
for y, row in enumerate(ROWS):
    assert len(row) == 16, (y, len(row))
    for x, c in enumerate(row):
        if c != ".":
            image.putpixel((x, y), COLOURS[c] + (255,))
image.save(OUT + "/multiblock_lens.png")
