#!/usr/bin/env python3
"""Draws all pictures of the mod: python3 branding/draw.py (needs Pillow)."""
import math
import random
import sys
from pathlib import Path

from PIL import Image

from pixels import FONT, TITLE, box, canvas, dot, outlined, save, save_still, sprite, text, text_width

OUT = Path(__file__).parent
FRAMES = 48
SPEED = 90  # milliseconds for each picture

# ---- Things ----

BELL = ['......bb......',
        '.....bgob.....',
        '.....yggo.....',
        '....yygggo....',
        '...yyggggoo...',
        '...yyggggoo...',
        '...yyggggoo...',
        '..yyygggggoo..',
        '..yygggggooo..',
        '..yygggggooo..',
        '.yyygggggoooo.',
        '.bbbbbbbbbbbb.',
        'yyyggggggggooo',
        'bbbbbbbbbbbbbb']


def villager(robe, shade, apron=None, hair=None):
    """Seen from the side, walking to the right. Two steps."""
    head = ['..nnnnn.', '..nnnnn.' if hair is None else '..' + hair * 5 + '.', '..kkkkk.', '..nnxkn.', '..nnnnNN', '..nnnnNN', '..NnnnN.']
    c, s = robe, shade
    a = apron or c
    body = [f'.{s}{c}{c}{c}{c}{c}.', f'.{s}{c}{s}{s}{s}{c}.', f'.{s}{s}nn{s}{a}.', f'.{s}{c}{a}{a}{a}{c}.', f'.{s}{c}{a}{a}{a}{c}.', f'.{s}{c}{a}{a}{a}{c}.', f'.{s}{c}{c}{c}{c}{c}.']
    return [outlined(head + body + ['..DD.DD.']), outlined(head + body + ['...DDD..'])]


def child(robe, shade):
    c, s = robe, shade
    rows = ['.nnnnn.', '.kkkkk.', '.nnxkn.', '.nnnnNN', '.NnnnN.', f'.{s}{c}{c}{c}.', f'.{s}{c}{c}{c}.', f'.{s}{c}{c}{c}.']
    return [outlined(rows + ['.D..D.']), outlined(rows + ['..DD..'])]


FARMER = villager('W', 'w', 'p')
FARMER = [outlined(['.lllllll', 'LLLLLLLLL'] + [row[1:-1].replace('k', 'k') for row in step[3:-1]]) for step in FARMER]
SMITH = villager('S', 'K', 'D')
WEAVER = villager('v', 'V', 'x')
FISHER = villager('q', 'Q', 'p')
GUARD = villager('s', 'S', 'R')
KID = child('t', 'T')
SWORD = ['....x', '...xX', '..xX.', 'b.X..', '.b...', 'w.b..']
HEART = ['.hh.hh.', 'hxhhhhH', 'hhhhhhH', '.hhhhH.', '..hhH..', '...H...']
SMALL_HEART = ['h.h', 'hhH', '.H.']
GEM = ['..mm..', '.xmmM.', 'xmmmMM', 'xmmMMM', 'xmmMMM', 'xmmMMM', '.mMMM.', '..MM..']
LOAF = ['..WWWW..', '.WgWgWg.', 'WWWWWWWw', 'wwwwwwww']
FISH = ['...qq..q', '.qqqqqqq', 'qkqqqQQ.', '.QQQQQ.Q']
HAMMER = ['sSSSs', 'sSSSs', '..W..', '..W..', '..w..', '..w..']


def turned(rows, degrees, size, pivot):
    """A picture of something that hangs from a point and swings."""
    width = max(map(len, rows))
    image = canvas(size, size)
    sin, cos = math.sin(math.radians(degrees)), math.cos(math.radians(degrees))
    for y in range(size):
        for x in range(size):
            dx, dy = x - size // 2 + 0.5, y - pivot[1] + 0.5
            sx, sy = cos * dx + sin * dy + width / 2, -sin * dx + cos * dy + pivot[1]
            i, j = math.floor(sx), math.floor(sy)
            if 0 <= j < len(rows) and 0 <= i < len(rows[j]) and rows[j][i] not in '. ':
                dot(image, x, y, rows[j][i])
    return image


def swinging_bell(phase, scale=1, reach=22):
    """The bell with its clapper, which always comes a little late."""
    angle = reach * math.sin(phase)
    rows = outlined(BELL)
    if scale > 1:
        rows = [''.join(letter * scale for letter in row) for row in rows for _ in range(scale)]
    size = len(rows) + 14 * scale
    image = canvas(size, size)
    late = reach * 1.5 * math.sin(phase - 0.7)
    length = 15.5 * scale
    x, y = size / 2 - math.sin(math.radians(late)) * length, math.cos(math.radians(late)) * length
    for i in range(-2 * scale, 2 * scale + 1):
        for j in range(-2 * scale, 2 * scale + 1):
            if i * i + j * j <= 5 * scale * scale:
                dot(image, round(x + i), round(y + j), 'k' if i * i + j * j > 2.2 * scale * scale else 'o')
    image.alpha_composite(turned(rows, angle, size, (0, 1)))
    return image


# ---- Buildings ----

def house(image, x, ground, width, height, roof, light, storeys=1, chimney=None, door=True):
    """Half-timbered, with the light on."""
    bright, dark = roof
    top = ground - height
    peak = width // 2 + 2
    if chimney is not None:
        box(image, x + chimney - 1, top - peak + 1, 5, peak, 'k')
        box(image, x + chimney, top - peak + 2, 3, peak, 's')
        box(image, x + chimney + 2, top - peak + 2, 1, peak, 'S')
        box(image, x + chimney - 1, top - peak + 1, 5, 1, 'S')
    box(image, x - 1, top, width + 2, height, 'k')
    box(image, x, top, width, height, 'p')
    box(image, x + width - 2, top, 2, height, 'P')
    box(image, x, ground - 3, width, 3, 's')
    for i in range(0, width, 4):
        dot(image, x + i + 1, ground - 2, 'S')
        dot(image, x + i + 3 if i + 3 < width else x + i, ground - 1, 'S')
    for i in (0, width - 1):
        box(image, x + i, top, 1, height - 3, 'w')
    for floor in range(storeys + 1):
        box(image, x, top + floor * (height - 3) // storeys, width, 1, 'd' if floor else 'w')
    # The roof hangs over on both sides.
    for i in range(peak + 1):
        left, right = x + width // 2 - 1 - i, x + (width + 1) // 2 + i
        y = top - peak + i
        box(image, left - 1, y, right - left + 3, 1, 'k')
        box(image, left, y, right - left + 1, 1, bright if i % 3 else dark)
        box(image, (left + right) // 2 + 1, y, right - (left + right) // 2, 1, dark)
    box(image, x + width // 2 - 2 - peak, top + 1, width + 7 - width % 2, 1, 'k')
    # Windows
    step = (height - 3) // storeys
    for floor in range(storeys):
        y = top + floor * step + step // 2 - 2
        places = [4, width - 9] if width > 18 else [width // 2 - 2]
        for n, i in enumerate(places):
            if floor == storeys - 1 and door and (n == 1 or len(places) == 1):
                continue
            is_on = light(n + floor * 2)
            box(image, x + i - 1, y - 1, 7, 7, 'd')
            box(image, x + i, y, 5, 5, 'l' if is_on else 'U')
            box(image, x + i + 3, y, 2, 5, 'L' if is_on else 'u')
            box(image, x + i + 2, y, 1, 5, 'd')
            box(image, x + i, y + 2, 5, 1, 'd')
    if door:
        i = width - 9 if width > 18 else width // 2 - 3
        box(image, x + i - 1, ground - 11, 8, 11, 'D')
        box(image, x + i, ground - 10, 6, 10, 'W')
        box(image, x + i + 3, ground - 10, 1, 10, 'w')
        box(image, x + i + 5, ground - 10, 1, 10, 'w')
        dot(image, x + i + 4, ground - 5, 'y')


def smoke(image, x, y, frame, frames=FRAMES):
    """Four puffs that rise one after another."""
    for n in range(4):
        life = ((frame + n * frames / 4) % frames) / frames
        size = 1 + int(life * 3.6)
        dx = round(math.sin(life * 7 + n) * 2 + life * 6)
        tone = (208, 176, 186) if life < 0.35 else (170, 136, 164) if life < 0.7 else (134, 104, 144)
        if life > 0.94:
            continue
        for i in range(-size, size + 1):
            for j in range(-size, size + 1):
                if i * i + j * j <= size * size * 0.8 + 0.3:
                    dot(image, x + dx + i, y - round(life * 22) + j, tone)


def stall(image, x, ground, frame):
    """Red and white, with bread, fish and flowers."""
    for i in (0, 21):
        box(image, x + i, ground - 18, 2, 18, 'd')
    box(image, x - 1, ground - 9, 25, 9, 'k')
    box(image, x, ground - 8, 23, 7, 'W')
    for i in range(0, 23, 6):
        box(image, x + i, ground - 8, 1, 7, 'w')
    box(image, x - 1, ground - 10, 25, 2, 'w')
    sprite(image, x + 2, ground - 14, LOAF)
    sprite(image, x + 12, ground - 14, FISH)
    box(image, x - 3, ground - 24, 29, 8, 'k')
    for i in range(27):
        stripe = (i // 4) % 2
        for j in range(6):
            dot(image, x - 2 + i, ground - 23 + j, ('x' if stripe else 'h') if j < 4 else ('X' if stripe else 'H'))
        if i % 4 in (1, 2):
            dot(image, x - 2 + i, ground - 17, 'X' if stripe else 'H')


def tree(image, x, ground, size):
    box(image, x - 1, ground - size, 3, size, 'd')
    dot(image, x + 1, ground - size // 2, 'D')
    for n, (dx, dy, r) in enumerate(((0, -size - 6, 7), (-6, -size - 1, 6), (6, -size - 1, 6), (0, -size + 1, 6))):
        for i in range(-r - 1, r + 2):
            for j in range(-r - 1, r + 2):
                d = i * i + j * j
                if d <= (r + 0.7) ** 2 and image.getpixel((min(image.width - 1, max(0, x + dx + i)), ground + dy + j))[:3] not in ((82, 136, 76), (52, 98, 70)):
                    dot(image, x + dx + i, ground + dy + j, 'F')
        for i in range(-r, r + 1):
            for j in range(-r, r + 1):
                if i * i + j * j <= (r - 0.4) ** 2:
                    dot(image, x + dx + i, ground + dy + j, 'E' if i + j * 1.5 < -1 else 'f')


# ---- Sky ----

SKY = [(38, 28, 66), (52, 36, 86), (78, 46, 104), (114, 58, 116), (158, 72, 116), (204, 92, 106), (238, 128, 92), (250, 168, 96), (252, 202, 122)]
DITHER = [[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]]


def sky(width, height, start=0, end=None):
    image = canvas(width, height)
    tones = SKY[start:end]
    for y in range(height):
        level = y / height * (len(tones) - 1)
        for x in range(width):
            tone = int(level) + (level % 1 > (DITHER[y % 4][x % 4] + 0.5) / 16)
            image.putpixel((x, y), tones[min(tone, len(tones) - 1)] + (255,))
    return image


def hills(image, base, height, color, seed):
    rng = random.Random(seed)
    waves = [(rng.uniform(0.6, 1), rng.uniform(18, 60), rng.uniform(0, 7)) for _ in range(4)]
    for x in range(image.width):
        top = base - round(sum(a * math.sin(x / l + p) for a, l, p in waves) / 4 * height + height / 2)
        box(image, x, top, 1, image.height - top, color)


def star(image, x, y, frame, n):
    bright = (math.sin((frame / FRAMES) * 2 * math.pi * (1 + n % 2) + n * 2.4) + 1) / 2
    dot(image, x, y, (252, 240, 214) if bright > 0.4 else (150, 126, 168))
    if bright > 0.86 and n % 3 == 0:
        for dx, dy in ((0, 1), (1, 0), (0, -1), (-1, 0)):
            dot(image, x + dx, y + dy, (196, 168, 190))


# ---- Pictures ----

def title(image, x, y, words, frame, gap=2):
    """Golden letters with a glint that runs over them."""
    width = text_width(words, TITLE, gap)
    layer = canvas(image.width, image.height)
    shine = (frame / FRAMES) * (width + 120) - 30

    def gold(at, row):
        if abs(at - x + row * 0.6 - shine) < 3:
            return 'x'
        return 'y' if row < 3 else 'g' if row < 8 else 'o'
    text(layer, x, y, words, gold, font=TITLE, gap=gap)
    solid = [(i, j) for j in range(layer.height) for i in range(layer.width) if layer.getpixel((i, j))[3]]
    for i, j in solid:
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1, 2, 3):
                dot(image, i + dx, j + dy, 'k' if dy < 2 else 'D')
    for i, j in solid:
        dot(image, i, j + 1, 'b')
    image.alpha_composite(layer)


def pace(frame, start, reach, offset=0.0):
    """To and fro. Says where someone is, which way they look, and which foot is in front."""
    t = (frame / FRAMES + offset) % 1
    there = t < 0.5
    at = start + round((t * 2 if there else 2 - t * 2) * reach)
    return at, not there, (at // 2) % 2


def banner_back(width, height, ground):
    image = sky(width, ground + 6)
    full = canvas(width, height)
    full.alpha_composite(image)
    # The sun goes down behind the hills.
    for r, tone in ((17, (252, 214, 140)), (14, (255, 236, 176))):
        for i in range(-r, r + 1):
            for j in range(-r, r + 1):
                if i * i + j * j <= r * r + 2:
                    dot(full, width // 2 + i, ground - 16 + j, tone)
    hills(full, ground - 8, 14, (122, 66, 112), 4)
    hills(full, ground - 2, 11, (84, 50, 96), 11)
    box(full, 0, ground, width, height - ground, 'E')
    box(full, 0, ground, width, 1, 'e')
    rng = random.Random(3)
    for _ in range(width):
        x, y = rng.randrange(width), rng.randrange(ground + 2, height)
        tone = rng.choice('efef')
        dot(full, x, y, tone)
        dot(full, x + 1, y - 1, tone)
    # The road through the village
    for x in range(width):
        edge = round(math.sin(x / 9) * 0.8 + math.sin(x / 23))
        box(full, x, ground + 7 + edge, 1, 8, 'P')
        dot(full, x, ground + 6 + edge, 'W')
        dot(full, x, ground + 15 + edge, 'W')
    for _ in range(width // 2):
        dot(full, rng.randrange(width), rng.randrange(ground + 8, ground + 14), rng.choice(['p', 'W']))
    for _ in range(26):
        x, y = rng.randrange(width), rng.choice([ground + 3, ground + 18, ground + 19, ground + 20])
        dot(full, x, y, rng.choice('hlxv'))
        dot(full, x, y + 1, 'f')
    return full


def banner(name):
    width, height, ground = 256, 104, 80
    back = banner_back(width, height, ground)
    rng = random.Random(8)
    stars = [(rng.randrange(width), rng.randrange(2, 38)) for _ in range(46)]
    frames = []
    for frame in range(FRAMES):
        image = back.copy()
        phase = frame / FRAMES * 2 * math.pi
        for n, (x, y) in enumerate(stars):
            star(image, x, y, frame, n)

        def light(house_number):
            return lambda n: (n * 3 + house_number * 5 + (1 if frame > FRAMES * 0.55 and house_number % 2 else 0)) % 7 != 0
        smoke(image, 27, 28, frame)
        smoke(image, 221, 26, (frame + 14) % FRAMES)
        tree(image, 6, ground, 12)
        house(image, 14, ground, 28, 30, ('r', 'R'), light(1), 2, chimney=11)
        house(image, 52, ground, 22, 19, ('u', 'U'), light(2))
        house(image, 172, ground, 24, 19, ('t', 'T'), light(3))
        house(image, 206, ground, 30, 32, ('r', 'R'), light(4), 2, chimney=14)
        tree(image, 249, ground, 11)
        stall(image, 88, ground + 3, frame)
        # The bell hangs in the middle of the square.
        middle = width // 2 + 1
        for side in (-14, 12):
            box(image, middle + side - 1, ground - 26, 4, 30, 'k')
            box(image, middle + side, ground - 25, 2, 28, 'W')
            box(image, middle + side + 1, ground - 25, 1, 28, 'w')
        box(image, middle - 17, ground - 28, 34, 5, 'k')
        box(image, middle - 16, ground - 27, 32, 3, 'W')
        box(image, middle - 16, ground - 25, 32, 1, 'w')
        bell = swinging_bell(phase * 4, reach=16)
        image.alpha_composite(bell, (middle - bell.width // 2, ground - 25))
        # A builder and their house
        # Villagers
        people = [(FARMER, 30, 40, 0.0, 9), (WEAVER, 150, 46, 0.3, 9), (KID, 112, 60, 0.62, 14), (SMITH, 66, 34, 0.55, 12)]
        for steps, start, reach, offset, y in people:
            x, flip, foot = pace(frame, start, reach, offset)
            sprite(image, x, ground + y - len(steps[0]) + 3, steps[foot], flip)
        x, flip, foot = pace(frame, 196, 40, 0.1)
        rows = GUARD[foot]
        sprite(image, x + (-4 if flip else 9), ground + 6 - 9, outlined(SWORD), flip)
        sprite(image, x, ground + 13 - len(rows) + 3, rows, flip)
        # Two who like each other
        rows = FISHER[0]
        sprite(image, 152, ground + 3 - len(rows) + 2, rows)
        sprite(image, 164, ground + 3 - len(rows) + 2, villager('h', 'H', 'x')[0], True)
        beat = frame % (FRAMES // 2)
        if beat < 18:
            sprite(image, 159, ground - 17 - beat // 2, outlined(SMALL_HEART))
        # Emeralds change hands
        beat = (frame + 8) % (FRAMES // 2)
        if beat < 12:
            sprite(image, 96, ground - 26 - beat // 2, outlined(['.m.', 'xmM', 'xmM', '.M.']))
        title(image, (width - text_width('BELLSTEAD', TITLE, 2)) // 2, 9, 'BELLSTEAD', frame)
        motto = 'VILLAGERS WITH A LIFE OF THEIR OWN'
        at = (width - text_width(motto)) // 2
        box(image, at - 4, 26, text_width(motto) + 8, 9, 'k')
        text(image, at, 28, motto, 'p')
        frames.append(image)
    save(frames, OUT / f'{name}.gif', 4, SPEED)
    save_still(frames[4], OUT / f'{name}.png', 4)


def logo():
    """The bell over the roofs of the village, in a rounded frame."""
    size = 64
    rng = random.Random(5)
    stars = [(rng.randrange(5, 59), rng.randrange(5, 30)) for _ in range(14)]
    full = sky(size, size, end=8)
    for x in range(size):
        for y in range(size):
            distance = math.hypot(x - size / 2 + 0.5, y - 46.5)
            if distance < 15:
                dot(full, x, y, (252, 202, 122) if distance > 13 else (255, 226, 150))
    hills(full, 53, 6, (84, 50, 96), 21)

    def picture(frame, bell):
        image = full.copy()
        for n, (x, y) in enumerate(stars):
            star(image, x, y, frame * 2, n)
        house(image, 4, 57, 17, 14, ('u', 'U'), lambda n: True, door=False)
        house(image, 43, 57, 17, 14, ('t', 'T'), lambda n: True, door=False)
        box(image, 0, 56, size, 8, 'E')
        box(image, 0, 56, size, 1, 'e')
        for y in range(5):
            box(image, 28 - y, 57 + y, 8 + 2 * y, 1, 'P' if y % 2 else 'W')
        box(image, 0, 7, size, 6, 'k')
        box(image, 0, 8, size, 4, 'W')
        box(image, 0, 11, size, 1, 'w')
        for x in (9, 22, 41, 54):
            box(image, x, 9, 3, 1, 'w')
        image.alpha_composite(bell, (size // 2 - bell.width // 2, 10))
        for i in range(size):
            for x, y in ((i, 0), (i, size - 1), (0, i), (size - 1, i), (i, 1), (i, size - 2), (1, i), (size - 2, i)):
                dot(image, x, y, 'k')
            for x, y in ((i, 2), (2, i)):
                if 2 <= i < size - 2:
                    dot(image, x, y, 'g')
            for x, y in ((i, size - 3), (size - 3, i)):
                if 2 <= i < size - 2:
                    dot(image, x, y, 'o')
        for x, y in ((0, 0), (1, 0), (0, 1), (2, 0), (0, 2)):
            for px, py in ((x, y), (size - 1 - x, y), (x, size - 1 - y), (size - 1 - x, size - 1 - y)):
                image.putpixel((px, py), (0, 0, 0, 0))
        return image

    half = FRAMES // 2
    save([picture(frame, swinging_bell(frame / half * 2 * math.pi, 2, 14)) for frame in range(half)], OUT / 'logo.gif', 8, SPEED, True)
    still = picture(6, swinging_bell(0, 2, 0))
    save_still(still, OUT / 'logo.png', 8)
    save_still(still, OUT.parent / 'src/main/resources/bellstead_logo.png', 4)


# ---- Headings, each with a little scene ----

ZOMBIE = [[row.replace('n', 'E').replace('N', 'f') for row in step] for step in villager('Q', 'U')]
WHEAT = [['.', '.', 'e'], ['.', 'e', 'E'], ['g', 'e', 'E'], ['y', 'g', 'o']]


def big_text(image, x, y, words, frame):
    small = canvas(text_width(words) + 2, 6)
    text(small, 0, 0, words, 'g')
    shine = frame / FRAMES * (small.width * 2 + 100) - 20
    marks = [(i * 2 + di, j * 2 + dj) for j in range(6) for i in range(small.width) if small.getpixel((i, j))[3] for di in (0, 1) for dj in (0, 1)]
    for i, j in marks:
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1, 2):
                dot(image, x + i + dx, y + j + dy, 'k')
    for i, j in marks:
        dot(image, x + i, y + j, 'x' if abs(i + j * 0.6 - shine) < 1.5 else 'y' if j < 3 else 'g' if j < 7 else 'o')


def families(image, frame, ground):
    sprite(image, 128, ground - 15, FISHER[0])
    sprite(image, 143, ground - 15, villager('h', 'H', 'x')[0], True)
    beat = frame % 24
    if beat < 18:
        sprite(image, 136, ground - 19 - beat // 4, outlined(SMALL_HEART))
    x, flip, foot = pace(frame, 158, 40)
    sprite(image, x, ground - 9, KID[foot], flip)
    x, flip, foot = pace(frame, 160, 36, 0.12)
    sprite(image, x, ground - 9, child('v', 'V')[foot], flip)


def homes(image, frame, ground):
    layer = canvas(image.width, image.height)
    house(layer, 168, ground, 28, 13, ('r', 'R'), lambda n: True)
    done = min(1, frame / (FRAMES * 0.75))
    top = round(image.height * (1 - done))
    image.alpha_composite(layer.crop((0, top, layer.width, layer.height)), (0, top))
    house(image, 206, ground, 22, 12, ('u', 'U'), lambda n: (n + frame // 24) % 3 != 0)
    foot = frame // 3 % 2
    sprite(image, 152, ground - 15, SMITH[0])
    if done < 1:
        sprite(image, 160, ground - 13 + 3 * foot, outlined(HAMMER))
    else:
        sprite(image, 153, ground - 21, outlined(SMALL_HEART))


def jobs(image, frame, ground):
    x, flip, foot = pace(frame, 122, 30)
    for i in range(9):
        age = min(3, ((frame + 48 - i * 2) % 48) // 9)
        for j, color in enumerate(WHEAT[age]):
            if color != '.':
                box(image, 124 + i * 4, ground - 3 + j, 2, 1, color)
    sprite(image, x, ground - 16, FARMER[foot], flip)
    box(image, 196, ground, 44, 4, 'Q')
    for i in range(5):
        box(image, 198 + (i * 9 + frame // 4) % 38, ground + 1 + i % 2, 4, 1, 'q')
    sprite(image, 184, ground - 15, FISHER[0])
    for i in range(9):
        dot(image, 193 + i, ground - 7 - i, 'W')
    bite = frame % 24 > 18
    for y in range(ground - 15, ground - 1 + bite):
        dot(image, 202, y, 'X')
    box(image, 201, ground - 2 + bite, 3, 2, 'h')
    if bite:
        sprite(image, 208, ground - 8 - frame % 24 + 18, outlined(FISH))


def market(image, frame, ground):
    stall(image, 168, ground, frame)
    sprite(image, 180, ground - 15, WEAVER[0], True)
    x, flip, foot = pace(frame, 126, 32)
    sprite(image, x, ground - 15, FARMER[foot], flip)
    beat = frame - FRAMES // 2 + 6
    if 0 <= beat < 12:
        sprite(image, 160 + beat, ground - 17 - round(4 * math.sin(beat / 12 * math.pi)), outlined(['.m.', 'xmM', 'xmM', '.M.']))
    x, flip, foot = pace(frame, 206, 22, 0.4)
    sprite(image, x, ground - 15, SMITH[foot], flip)


def guards(image, frame, ground):
    x, flip, foot = pace(frame, 196, 14, 0.5)
    sprite(image, x, ground - 15, ZOMBIE[foot], True)
    guard, flip, foot = pace(frame, 146, 32)
    strike = 15 <= frame < 23
    sprite(image, guard + (9 if not flip else -4), ground - 13 + (3 if strike else 0), outlined(SWORD), flip)
    sprite(image, guard, ground - 15, GUARD[foot], flip)
    if strike:
        for dx, dy in ((0, 0), (3, -2), (2, 3), (5, 1)):
            dot(image, guard + 18 + dx, ground - 9 + dy, 'x')
    sprite(image, 126, ground - 9, KID[0])


def friends(image, frame, ground):
    sprite(image, 140, ground - 15, villager('q', 'Q', 'x')[0])
    sprite(image, 176, ground - 15, villager('t', 'T', 'p')[0], True)
    beat = frame % 24
    there = min(1, beat / 14)
    x = round(150 + 20 * there) if frame < 24 else round(170 - 20 * there)
    y = ground - 12 - round(6 * math.sin(there * math.pi))
    sprite(image, x, y, outlined(GEM if frame < 24 else LOAF))
    if beat > 14:
        sprite(image, 178 if frame < 24 else 142, ground - 20 - (beat - 14) // 3, outlined(SMALL_HEART))
    x, flip, foot = pace(frame, 196, 26, 0.2)
    sprite(image, x, ground - 9, child('v', 'V')[foot], flip)


HEADINGS = {'families': ('FAMILIES', families), 'homes': ('HOMES', homes), 'jobs': ('JOBS', jobs), 'market': ('MARKET', market),
            'guards': ('GUARDS', guards), 'friends': ('FRIENDS', friends)}


def heading(name):
    words, play = HEADINGS[name]
    width, height, ground = 240, 36, 30
    back = sky(width, ground, 0, 5) if name == 'guards' else sky(width, ground, 1, 8)
    full = canvas(width, height)
    full.alpha_composite(back)
    hills(full, ground - 3, 6, (84, 50, 96) if name != 'guards' else (46, 32, 74), len(name) * 3)
    box(full, 0, ground, width, 6, 'E')
    box(full, 0, ground, width, 1, 'e')
    rng = random.Random(name)
    for _ in range(60):
        dot(full, rng.randrange(width), rng.randrange(ground + 2, height), rng.choice('efe'))
    stars = [(rng.randrange(width), rng.randrange(1, 16)) for _ in range(16)]
    frames = []
    for frame in range(FRAMES):
        image = full.copy()
        for n, (x, y) in enumerate(stars):
            star(image, x, y, frame, n)
        play(image, frame, ground)
        big_text(image, 10, 11, words, frame)
        for i in range(height):
            for x in (0, width - 1):
                dot(image, x, i, 'k')
        for i in range(width):
            for y in (0, height - 1):
                dot(image, i, y, 'k')
        for x, y in ((0, 0), (width - 1, 0), (0, height - 1), (width - 1, height - 1)):
            image.putpixel((x, y), (0, 0, 0, 0))
        frames.append(image)
    save(frames, OUT / f'{name}.gif', 4, SPEED, True)


if __name__ == '__main__':
    for picture in sys.argv[1:] or ['banner', 'logo', *HEADINGS]:
        if picture in HEADINGS:
            heading(picture)
        else:
            {'banner': lambda: banner('banner'), 'logo': logo}[picture]()
