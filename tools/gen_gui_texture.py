"""Generates the Frequency Lens GUI panel texture (themed top half of the filter menu).

Usage: python3 tools/gen_gui_texture.py [output_dir]

Writes frequency_lens.png (the lens menu), frequency_lens_settings.png (the settings screen) and
multiblock_report.png (the Multiblock Lens report).

The texture is 256x256; the panel occupies the top-left 176x114, and the source-toggle button sprites
sit below it (see BUTTONS_V). The vanilla player-inventory
section is drawn beneath it at runtime from Minecraft's own generic_54.png, so the panel's bottom
edge is built to join it: open (no bottom border), and the outer outline plus the vanilla-style
side bevel continue down into the inventory section.
"""
import math
import random
import sys

from PIL import Image

W, H = 176, 114
TRAY_Y = 86                        # divider above the "Search in" row of source toggles
BUTTONS_V = 128                    # sprites: 20x20 on, off, hover outline; 9x9 "skipped" cross
SLOT_X, SLOT_Y = 79, 31            # 18x18 slot frame (item renders at +1,+1)
CX, CY = SLOT_X + 9, SLOT_Y + 9    # lens centre

BLACK = (0, 0, 0, 255)
CLEAR = (0, 0, 0, 0)
# Vanilla container bevel colours, used where the panel meets the inventory section.
V_LIGHT = (255, 255, 255, 255)
V_FILL = (198, 198, 198, 255)
V_DARK = (85, 85, 85, 255)

DEEP = (24, 12, 38)
MID = (52, 26, 82)
RIM_LIGHT = (176, 128, 232, 255)
RIM_DARK = (34, 16, 54, 255)
GOLD_HI = (255, 226, 120, 255)
GOLD = (232, 186, 62, 255)
GOLD_LO = (158, 104, 24, 255)
TEAL = (111, 230, 210)
GLASS_DEEP = (30, 12, 50)
GLASS = (88, 38, 128)


GEAR_U, BACK_U = 80, 100          # 20x20 button sprites at BUTTONS_V; hover reuses the outline at u=40
# Glyphs: '#' light, '+' shade. The gear is 15x15 (an 8-tooth cog with a square axle hole, shaded on
# its lower-right edges and inside the top-left of the hole); the arrow is 12x12.
GEAR = [
    "               ",
    "      ##+      ",
    "  #+  ##+  #+  ",
    "  +#########+  ",
    "   ########+   ",
    "   ###+++##+   ",
    " ####+   ####+ ",
    " ####+   ####+ ",
    " ++##+   ###++ ",
    "   ########+   ",
    "   ########+   ",
    "  ##++###++#+  ",
    "  ++  ##+  ++  ",
    "      +++      ",
    "               ",
]
BACK = [
    "            ",
    "     #      ",
    "    ##      ",
    "   ###      ",
    "  ######### ",
    " ##########+",
    " ##########+",
    "  #########+",
    "   ###+++++ ",
    "    ##+     ",
    "     #+     ",
    "            ",
]
# On/off switch sprites (28x14) for yes/no settings, below the buttons: on, off, then the hover outline.
SWITCH_V = BUTTONS_V + 22
SWITCH_W, SWITCH_H = 28, 14
SWITCH_ON_U, SWITCH_OFF_U, SWITCH_HOVER_U = 0, 30, 60
GLYPH_LIGHT = (236, 222, 255, 255)
GLYPH_SHADE = (150, 110, 200, 255)


def glyph(px, x0, y0, rows):
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c == "#":
                px[x0 + x, y0 + y] = GLYPH_LIGHT
            elif c == "+":
                px[x0 + x, y0 + y] = GLYPH_SHADE


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def main(out):
    img = Image.new("RGBA", (256, 256), CLEAR)
    px = img.load()
    rnd = random.Random(1337)

    # --- background: vertical gradient, deep at the top --------------------------------------
    for y in range(H):
        t = y / (H - 1)
        col = lerp(DEEP, MID, t ** 0.8)
        for x in range(W):
            px[x, y] = col + (255,)

    # --- subtle radial glow behind the lens ----------------------------------------------------
    for y in range(H):
        for x in range(W):
            d = math.hypot(x - CX, y - CY)
            if d < 46:
                g = (1 - d / 46) ** 2 * 0.35
                r, gg, b, a = px[x, y]
                px[x, y] = lerp((r, gg, b), (150, 80, 210), g) + (255,)

    # --- starfield specks ---------------------------------------------------------------------
    for _ in range(70):
        x, y = rnd.randrange(5, W - 5), rnd.randrange(5, TRAY_Y - 2)
        if math.hypot(x - CX, y - CY) < 26:
            continue
        c = rnd.choice([(150, 105, 210), (190, 150, 240), TEAL, (120, 80, 170)])
        px[x, y] = c + (255,)

    # --- "frequency" signal arcs radiating left and right of the lens --------------------------
    for i, radius in enumerate((30, 37, 44, 51)):
        alpha = 0.72 - i * 0.16
        for deg10 in range(-280, 281):
            a = math.radians(deg10 / 10)
            for side in (1, -1):
                x = CX + side * radius * math.cos(a)
                y = CY + radius * math.sin(a)
                xi, yi = int(round(x)), int(round(y))
                if 4 <= xi < W - 4 and 4 <= yi < H - 5:
                    r, g, b, _ = px[xi, yi]
                    px[xi, yi] = lerp((r, g, b), TEAL, alpha) + (255,)

    # --- lens: glass disc, gold ring with bevel ----------------------------------------------------
    R_OUT, R_IN = 22.5, 18.5
    for y in range(CY - 24, CY + 25):
        for x in range(CX - 24, CX + 25):
            dx, dy = x + 0.5 - (CX + 0.0), y + 0.5 - (CY + 0.0)
            d = math.hypot(dx, dy)
            if d <= R_IN:
                t = min(1.0, d / R_IN)
                px[x, y] = lerp(GLASS_DEEP, GLASS, t ** 1.6) + (255,)
            elif d <= R_OUT:
                # light from the top-left
                light = (-dx - dy) / (d * math.sqrt(2))
                if d > R_OUT - 0.9 or d < R_IN + 0.9:
                    px[x, y] = RIM_DARK if d > R_OUT - 0.9 else GOLD_LO
                elif light > 0.45:
                    px[x, y] = GOLD_HI
                elif light > -0.35:
                    px[x, y] = GOLD
                else:
                    px[x, y] = GOLD_LO
            elif d <= R_OUT + 1.0:
                px[x, y] = RIM_DARK

    # glass glint (top-left) and teal sparkle (bottom-right)
    for (x, y) in [(CX - 12, CY - 9), (CX - 11, CY - 10), (CX - 10, CY - 11), (CX - 9, CY - 12),
                   (CX - 12, CY - 8), (CX - 8, CY - 12)]:
        px[x, y] = (236, 222, 255, 255)
    for (x, y) in [(CX + 11, CY + 7), (CX + 10, CY + 9), (CX + 12, CY + 6)]:
        px[x, y] = TEAL + (255,)

    # --- the filter slot: vanilla-shaped bevel in themed colours --------------------------------
    for y in range(SLOT_Y, SLOT_Y + 18):
        for x in range(SLOT_X, SLOT_X + 18):
            px[x, y] = (22, 10, 36, 255)
    for i in range(17):
        px[SLOT_X + i, SLOT_Y] = (12, 4, 20, 255)          # top shadow
        px[SLOT_X, SLOT_Y + i] = (12, 4, 20, 255)          # left shadow
        px[SLOT_X + 1 + i, SLOT_Y + 17] = TEAL + (255,)    # bottom highlight
        px[SLOT_X + 17, SLOT_Y + 1 + i] = TEAL + (255,)    # right highlight
    px[SLOT_X + 17, SLOT_Y] = (60, 120, 130, 255)
    px[SLOT_X, SLOT_Y + 17] = (60, 120, 130, 255)
    # little gold "crosshair" ticks at the slot's midpoints, pointing outward to the ring
    for t in (1, 2):
        px[CX - 1, SLOT_Y - t] = GOLD
        px[CX, SLOT_Y - t] = GOLD
        px[CX - 1, SLOT_Y + 17 + t] = GOLD
        px[CX, SLOT_Y + 17 + t] = GOLD
        px[SLOT_X - t, CY - 1] = GOLD
        px[SLOT_X - t, CY] = GOLD
        px[SLOT_X + 17 + t, CY - 1] = GOLD
        px[SLOT_X + 17 + t, CY] = GOLD

    # --- frame ----------------------------------------------------------------------------------
    # outer black outline with rounded top corners (vanilla shape), open at the bottom
    for x in range(W):
        for y in range(H):
            if x in (0, W - 1) or y == 0:
                px[x, y] = BLACK
    for (x, y) in [(0, 0), (1, 0), (0, 1), (W - 1, 0), (W - 2, 0), (W - 1, 1)]:
        px[x, y] = CLEAR
    px[1, 1] = BLACK
    px[W - 2, 1] = BLACK
    # themed inner bevel: light on top/left, dark on right
    for x in range(2, W - 2):
        px[x, 1] = RIM_LIGHT
        px[x, 2] = RIM_LIGHT
    for y in range(2, H):
        px[1, y] = RIM_LIGHT
        px[2, y] = RIM_LIGHT
        px[W - 2, y] = RIM_DARK
        px[W - 3, y] = RIM_DARK
    px[2, 2] = RIM_LIGHT
    px[W - 3, 2] = (110, 70, 160, 255)
    # gold trim just inside the bevel
    for x in range(4, W - 4):
        px[x, 4] = GOLD_LO
    for y in range(4, H - 3):
        px[4, y] = GOLD_LO
        px[W - 5, y] = GOLD_LO
    # corner rivets
    for (x, y) in [(6, 6), (W - 7, 6)]:
        px[x, y] = GOLD_HI
        px[x + 1, y] = GOLD
        px[x, y + 1] = GOLD
        px[x + 1, y + 1] = GOLD_LO

    # --- tray for the source toggles: darker band under a dotted gold divider ---------------------
    for y in range(TRAY_Y + 1, H - 4):
        for x in range(5, W - 5):
            r, g, b, _ = px[x, y]
            px[x, y] = lerp((r, g, b), (14, 6, 24), 0.45) + (255,)
    for x in range(8, W - 8):
        px[x, TRAY_Y] = GOLD_LO if x % 3 else RIM_DARK
    for (x, y) in [(6, TRAY_Y), (W - 7, TRAY_Y)]:
        px[x, y] = GOLD_HI
    # a few faint specks so the tray still reads as part of the starfield
    for _ in range(10):
        x, y = rnd.randrange(8, W - 8), rnd.randrange(TRAY_Y + 3, H - 6)
        px[x, y] = (90, 60, 130, 255)

    # --- source-toggle button sprites ---------------------------------------------------------
    def button(u, fill_top, fill_bottom, light, dark):
        for y in range(20):
            for x in range(20):
                edge = x in (0, 19) or y in (0, 19)
                if edge:
                    px[u + x, BUTTONS_V + y] = BLACK
                    continue
                if y == 1 or x == 1:
                    px[u + x, BUTTONS_V + y] = light
                elif y == 18 or x == 18:
                    px[u + x, BUTTONS_V + y] = dark
                else:
                    px[u + x, BUTTONS_V + y] = lerp(fill_top, fill_bottom, (y - 2) / 15) + (255,)
        for (x, y) in [(0, 0), (19, 0), (0, 19), (19, 19)]:
            px[u + x, BUTTONS_V + y] = CLEAR

    button(0, (60, 30, 96), (34, 16, 58), TEAL + (255,), (40, 110, 110, 255))      # searched
    button(20, (30, 18, 44), (18, 10, 28), (70, 54, 92, 255), (22, 14, 32, 255))     # skipped
    for i in range(20):                                                               # hover outline
        for (x, y) in [(i, 0), (i, 19), (0, i), (19, i)]:
            px[40 + x, BUTTONS_V + y] = GOLD_HI
    for (x, y) in [(0, 0), (19, 0), (0, 19), (19, 19)]:
        px[40 + x, BUTTONS_V + y] = CLEAR
    RED, RED_DARK = (235, 70, 70, 255), (120, 20, 30, 255)                          # "skipped" cross
    for i in range(9):
        for (x, y) in [(i, i), (8 - i, i)]:
            px[60 + x, BUTTONS_V + y] = RED
            if x + 1 < 9:
                px[60 + x + 1, BUTTONS_V + y] = RED_DARK if px[60 + x + 1, BUTTONS_V + y] != RED else RED

    # --- settings (gear) and back (arrow) buttons: the "searched" button face with a glyph -------
    button(GEAR_U, (60, 30, 96), (34, 16, 58), TEAL + (255,), (40, 110, 110, 255))
    button(BACK_U, (60, 30, 96), (34, 16, 58), TEAL + (255,), (40, 110, 110, 255))
    glyph(px, GEAR_U + 3, BUTTONS_V + 3, GEAR)
    glyph(px, BACK_U + 4, BUTTONS_V + 4, BACK)

    # --- on/off switch: a rounded track with a square knob, right (lit) when on ----------------
    def switch(u, on):
        for y in range(SWITCH_H):
            for x in range(SWITCH_W):
                corner = (x in (0, SWITCH_W - 1)) and (y in (0, SWITCH_H - 1))
                if corner:
                    continue
                if x in (0, SWITCH_W - 1) or y in (0, SWITCH_H - 1):
                    px[u + x, SWITCH_V + y] = BLACK
                elif y == 1:
                    px[u + x, SWITCH_V + y] = (10, 40, 40, 255) if on else (14, 8, 22, 255)   # inset shadow
                else:
                    top, bottom = ((40, 150, 140), (24, 96, 92)) if on else ((30, 18, 44), (20, 12, 30))
                    px[u + x, SWITCH_V + y] = lerp(top, bottom, (y - 2) / (SWITCH_H - 4)) + (255,)
        k = 10                                                     # knob size
        kx = SWITCH_W - 2 - k if on else 2
        ky = 2
        hi, fill, lo = (GOLD_HI, GOLD, GOLD_LO) if on else ((200, 186, 220, 255), (150, 132, 176, 255),
                                                            (84, 70, 104, 255))
        for y in range(k):
            for x in range(k):
                c = hi if (x == 0 or y == 0) else lo if (x == k - 1 or y == k - 1) else fill
                px[u + kx + x, SWITCH_V + ky + y] = c
        if on:                                                     # small "on" tick mark in the track
            for y in range(4, SWITCH_H - 4):
                px[u + 6, SWITCH_V + y] = TEAL + (255,)
        else:                                                      # small "off" ring in the track
            for (x, y) in [(18, 5), (19, 5), (20, 5), (17, 6), (21, 6), (17, 7), (21, 7), (18, 8), (19, 8),
                           (20, 8)]:
                px[u + x + 1, SWITCH_V + y] = (110, 90, 140, 255)

    switch(SWITCH_ON_U, True)
    switch(SWITCH_OFF_U, False)
    for x in range(SWITCH_W):                                      # hover outline
        for y in range(SWITCH_H):
            edge = x in (0, SWITCH_W - 1) or y in (0, SWITCH_H - 1)
            corner = (x in (0, SWITCH_W - 1)) and (y in (0, SWITCH_H - 1))
            if edge and not corner:
                px[SWITCH_HOVER_U + x, SWITCH_V + y] = GOLD_HI

    # --- seam into the vanilla inventory section ---------------------------------------------
    # gold divider bar, then the last two rows switch to vanilla bevel colours so the side borders
    # flow continuously into generic_54's inventory section.
    for x in range(3, W - 3):
        px[x, H - 4] = GOLD_HI
        px[x, H - 3] = GOLD_LO
    for y in (H - 2, H - 1):
        for x in range(3, W - 3):
            px[x, y] = V_FILL
        px[1, y] = V_LIGHT
        px[2, y] = V_LIGHT
        px[W - 2, y] = V_DARK
        px[W - 3, y] = V_DARK
    px[3, H - 4] = GOLD_LO
    px[W - 4, H - 4] = GOLD_LO

    img.save(out)


SW, SH = 176, 166                 # settings panel size
HEADER_Y = 28                      # dotted divider under the settings title


def settings_panel(out, SW=SW, SH=SH, HEADER_Y=HEADER_Y):
    """The settings screen: a closed themed panel with a title header; rows are drawn at runtime."""
    img = Image.new("RGBA", (256, 256), CLEAR)
    px = img.load()
    rnd = random.Random(4242)
    for y in range(SH):
        col = lerp(DEEP, MID, (y / (SH - 1)) ** 0.8)
        for x in range(SW):
            px[x, y] = col + (255,)
    for _ in range(90):
        x, y = rnd.randrange(6, SW - 6), rnd.randrange(6, SH - 6)
        px[x, y] = rnd.choice([(150, 105, 210), (190, 150, 240), TEAL, (120, 80, 170)]) + (255,)
    # header band
    for y in range(5, HEADER_Y):
        for x in range(5, SW - 5):
            r, g, b, _ = px[x, y]
            px[x, y] = lerp((r, g, b), (14, 6, 24), 0.35) + (255,)
    for x in range(8, SW - 8):
        px[x, HEADER_Y] = GOLD_LO if x % 3 else RIM_DARK
    # frame: black outline with rounded corners, light bevel top/left, dark bottom/right, gold trim
    for x in range(SW):
        px[x, 0] = BLACK
        px[x, SH - 1] = BLACK
    for y in range(SH):
        px[0, y] = BLACK
        px[SW - 1, y] = BLACK
    for (x, y) in [(0, 0), (1, 0), (0, 1), (SW - 1, 0), (SW - 2, 0), (SW - 1, 1),
                   (0, SH - 1), (1, SH - 1), (0, SH - 2), (SW - 1, SH - 1), (SW - 2, SH - 1), (SW - 1, SH - 2)]:
        px[x, y] = CLEAR
    for (x, y) in [(1, 1), (SW - 2, 1), (1, SH - 2), (SW - 2, SH - 2)]:
        px[x, y] = BLACK
    for x in range(2, SW - 2):
        px[x, 1] = RIM_LIGHT
        px[x, 2] = RIM_LIGHT
        px[x, SH - 2] = RIM_DARK
        px[x, SH - 3] = RIM_DARK
    for y in range(2, SH - 2):
        px[1, y] = RIM_LIGHT
        px[2, y] = RIM_LIGHT
        px[SW - 2, y] = RIM_DARK
        px[SW - 3, y] = RIM_DARK
    for x in range(4, SW - 4):
        px[x, 4] = GOLD_LO
        px[x, SH - 5] = GOLD_LO
    for y in range(4, SH - 4):
        px[4, y] = GOLD_LO
        px[SW - 5, y] = GOLD_LO
    for (x, y) in [(6, 6), (SW - 8, 6), (6, SH - 8), (SW - 8, SH - 8)]:
        px[x, y] = GOLD_HI
        px[x + 1, y] = GOLD
        px[x, y + 1] = GOLD
        px[x + 1, y + 1] = GOLD_LO
    img.save(out)


if __name__ == "__main__":
    base = sys.argv[1] if len(sys.argv) > 1 else "src/main/resources/assets/frequencylens/textures/gui"
    main(base + "/frequency_lens.png")
    settings_panel(base + "/frequency_lens_settings.png")
    settings_panel(base + "/multiblock_report.png", 232, 220, 32)
