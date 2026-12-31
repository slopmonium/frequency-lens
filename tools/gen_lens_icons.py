"""Generates the item textures of the lenses: one shape, with its own colours and glass for each.

Usage: python3 tools/gen_lens_icons.py [output_dir]
"""
import sys

from PIL import Image

OUT = sys.argv[1] if len(sys.argv) > 1 else "src/main/resources/assets/frequencylens/textures/item"

# The ring's outer edge is a circle around a pixel corner, so every side of the lens is the same.
CENTRE_X, CENTRE_Y, RADIUS = 9, 7, 6

# 'o' outline, 'H'/'h' handle light/dark
HANDLE = {
    11: "..oh",
    12: ".oHhh",
    13: "oHhho",
    14: "ohho",
    15: ".oo",
}


def in_disc(x, y):
    dx, dy = x + 0.5 - CENTRE_X, y + 0.5 - CENTRE_Y
    return dx * dx + dy * dy <= RADIUS * RADIUS


def neighbours(x, y):
    return (x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1)


def lens(name, colours, glass):
    """colours: o outline, H/h handle, R/r ring, G/g glass (light/dark). glass: pixels drawn on top of it."""
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))

    def put(x, y, colour):
        image.putpixel((x, y), colour + (255,))

    for y, row in HANDLE.items():
        for x, key in enumerate(row):
            if key != ".":
                put(x, y, colours[key])
    for y in range(16):
        for x in range(16):
            # Lit from the top left
            side = (x + 0.5 - CENTRE_X) + (y + 0.5 - CENTRE_Y)
            if not in_disc(x, y):
                if any(in_disc(*n) for n in neighbours(x, y)):
                    put(x, y, colours["o"])
            elif not all(in_disc(*n) for n in neighbours(x, y)):
                put(x, y, colours["R" if side < 3 else "r"])
            else:
                # The shaded part is what a lit circle, moved towards the light, leaves over
                lit = (x + 1.5 - CENTRE_X) ** 2 + (y + 1.5 - CENTRE_Y) ** 2 <= 20
                put(x, y, colours["G" if lit else "g"])
    for x, y, colour in glass:
        put(x, y, colour)
    image.save(f"{OUT}/{name}.png")


WHITE, TEAL = (255, 255, 255), (120, 235, 215)
lens("frequency_lens", {
    "o": (43, 25, 52), "H": (122, 84, 48), "h": (84, 56, 30), "R": (232, 186, 62), "r": (176, 124, 32),
    "G": (122, 52, 170), "g": (80, 30, 120),
}, [(7, 4, WHITE), (8, 4, WHITE), (6, 5, WHITE), (7, 5, TEAL), (6, 6, TEAL),
    (11, 6, TEAL), (11, 7, TEAL), (10, 8, TEAL)])


def block(x, y, light, dark):
    return [(x, y, light), (x + 1, y, light), (x, y + 1, light), (x + 1, y + 1, dark)]


TEAL_DARK, RED, RED_DARK = (58, 150, 148), (255, 104, 88), (176, 44, 48)
lens("multiblock_lens", {
    "o": (27, 24, 38), "H": (110, 120, 138), "h": (70, 78, 96), "R": (200, 211, 225), "r": (112, 126, 146),
    "G": (36, 52, 86), "g": (27, 39, 66),
}, block(6, 4, TEAL, TEAL_DARK) + block(10, 4, RED, RED_DARK)
   + block(6, 8, TEAL, TEAL_DARK) + block(10, 8, TEAL, TEAL_DARK))
# Three machines on a pipe, with the slow one marked
lens("line_lens", {
    "o": (22, 32, 30), "H": (150, 104, 62), "h": (104, 70, 40), "R": (222, 146, 84), "r": (150, 84, 42),
    "G": (24, 62, 66), "g": (17, 45, 50),
}, [(x, 7, (120, 140, 150)) for x in range(5, 13)] + block(5, 6, TEAL, TEAL_DARK) + block(8, 6, RED, RED_DARK)
   + block(11, 6, TEAL, TEAL_DARK) + [(7, 4, WHITE), (8, 4, WHITE)])
