"""Small helpers for drawing pixel art: a palette, sprites written as text, letters, and saving animations."""
from PIL import Image

INK = (27, 20, 38)
PALETTE = {
    'k': INK, 'K': (52, 38, 62),
    # bell and lettering
    'y': (255, 236, 150), 'g': (250, 190, 62), 'o': (216, 132, 40), 'b': (150, 78, 38),
    # wood
    'W': (176, 118, 70), 'w': (134, 84, 54), 'd': (92, 56, 44), 'D': (64, 40, 40),
    # plaster and stone
    'p': (238, 218, 184), 'P': (206, 176, 146), 's': (138, 134, 150), 'S': (98, 92, 114),
    # roofs
    'r': (198, 76, 62), 'R': (148, 48, 56), 'u': (76, 108, 158), 'U': (52, 74, 122), 't': (72, 146, 116), 'T': (46, 104, 92),
    # light in windows
    'l': (255, 226, 130), 'L': (248, 168, 74),
    # grass and leaves
    'e': (122, 178, 82), 'E': (82, 136, 76), 'f': (52, 98, 70), 'F': (36, 68, 62),
    # skin
    'n': (222, 164, 126), 'N': (184, 118, 94),
    # gems, hearts, water, clothes
    'm': (104, 238, 144), 'M': (38, 176, 104), 'h': (242, 84, 104), 'H': (176, 44, 82), 'q': (96, 190, 226), 'Q': (56, 122, 190),
    'v': (150, 96, 170), 'V': (104, 62, 130), 'x': (250, 246, 236), 'X': (196, 192, 206),
}

FONT = {
    'A': '.##. #..# #### #..# #..#', 'B': '###. #..# ###. #..# ###.', 'C': '.### #... #... #... .###', 'D': '###. #..# #..# #..# ###.',
    'E': '#### #... ###. #... ####', 'F': '#### #... ###. #... #...', 'G': '.### #... #.## #..# .###', 'H': '#..# #..# #### #..# #..#',
    'I': '### .#. .#. .#. ###', 'J': '..## ...# ...# #..# .##.', 'K': '#..# #.#. ##.. #.#. #..#', 'L': '#... #... #... #... ####',
    'M': '#...# ##.## #.#.# #...# #...#', 'N': '#..# ##.# #.## #..# #..#', 'O': '.##. #..# #..# #..# .##.', 'P': '###. #..# ###. #... #...',
    'Q': '.##. #..# #..# #.#. .#.#', 'R': '###. #..# ###. #.#. #..#', 'S': '.### #... .##. ...# ###.', 'T': '##### ..#.. ..#.. ..#.. ..#..',
    'U': '#..# #..# #..# #..# .##.', 'V': '#...# #...# .#.#. .#.#. ..#..', 'W': '#...# #...# #.#.# ##.## #...#', 'X': '#..# #..# .##. #..# #..#',
    'Y': '#...# .#.#. ..#.. ..#.. ..#..', 'Z': '#### ..#. .#.. #... ####', '0': '.##. #..# #..# #..# .##.', '1': '.#. ##. .#. .#. ###',
    '2': '###. ...# .##. #... ####', '3': '###. ...# .##. ...# ###.', '4': '#..# #..# #### ...# ...#', '5': '#### #... ###. ...# ###.',
    '6': '.##. #... ###. #..# .##.', '7': '#### ...# ..#. .#.. .#..', '8': '.##. #..# .##. #..# .##.', '9': '.##. #..# .### ...# .##.',
    '.': '. . . . #', ',': '.. .. .. .# #.', '&': '.#.. #.#. .#.. #.#. .#.#', '+': '... .#. ### .#. ...', '-': '... ... ### ... ...', "'": '# # . . .', '!': '# # # . #',
}

# Wide letters for the title.
TITLE = {
    'B': '########. ######### ###...### ###...### ########. ######### ###...### ###...### ###...### ######### ########.',
    'E': '######## ######## ###..... ###..... ######.. ######.. ###..... ###..... ###..... ######## ########',
    'L': '###..... ###..... ###..... ###..... ###..... ###..... ###..... ###..... ###..... ######## ########',
    'S': '.######## ######### ###...... ###...... ########. .######## ......### ......### ......### ######### ########.',
    'T': '######### ######### ...###... ...###... ...###... ...###... ...###... ...###... ...###... ...###... ...###...',
    'A': '..#####.. .#######. ###...### ###...### ###...### ######### ######### ###...### ###...### ###...### ###...###',
    'D': '#######.. ########. ###...### ###...### ###...### ###...### ###...### ###...### ###...### ########. #######..',
}


def canvas(width, height, color=(0, 0, 0, 0)):
    return Image.new('RGBA', (width, height), color)


def rgb(color):
    return PALETTE[color] if isinstance(color, str) else color


def dot(image, x, y, color):
    if 0 <= x < image.width and 0 <= y < image.height:
        image.putpixel((int(x), int(y)), tuple(rgb(color))[:3] + (255,))


def box(image, x, y, width, height, color):
    for i in range(width):
        for j in range(height):
            dot(image, x + i, y + j, color)


def sprite(image, x, y, rows, flip=False, swap=None):
    """Draws rows of palette letters; '.' and blanks are see-through."""
    for j, row in enumerate(rows):
        for i, letter in enumerate(row):
            if letter not in '. ':
                letter = (swap or {}).get(letter, letter)
                dot(image, x + (len(row) - 1 - i if flip else i), y + j, letter)


def outlined(rows):
    """Adds a dark line around a sprite."""
    width = max(map(len, rows)) + 2
    grid = ['.' * width] + ['.' + row.ljust(width - 2, '.') + '.' for row in rows] + ['.' * width]
    result = []
    for j, row in enumerate(grid):
        line = ''
        for i, letter in enumerate(row):
            near = any(0 <= j + dy < len(grid) and 0 <= i + dx < width and grid[j + dy][i + dx] not in '.' for dx, dy in ((0, 1), (1, 0), (0, -1), (-1, 0)))
            line += 'k' if letter == '.' and near else letter
        result.append(line)
    return result


def text_width(text, font=FONT, gap=1, space=3):
    return sum((space if letter == ' ' else len(font[letter].split()[0])) + gap for letter in text) - gap


def text(image, x, y, words, color, shadow=None, font=FONT, gap=1, space=3):
    for offset, tone in ((1, shadow), (0, color)):
        if tone is None:
            continue
        at = x
        for letter in words:
            if letter == ' ':
                at += space + gap
                continue
            rows = font[letter].split()
            for j, row in enumerate(rows):
                for i, mark in enumerate(row):
                    if mark == '#':
                        dot(image, at + i + offset, y + j + offset, tone(at + i, j) if callable(tone) else tone)
            at += len(rows[0]) + gap


def paste(image, other, x, y):
    image.alpha_composite(other, (x, y)) if x >= 0 and y >= 0 else image.alpha_composite(other.crop((max(0, -x), max(0, -y), other.width, other.height)), (max(0, x), max(0, y)))


def save(frames, path, scale, duration, is_transparent=False):
    """Writes a GIF with one set of colours for all frames, so that nothing flickers."""
    colors = sorted({pixel[:3] for frame in frames for pixel in frame.getdata() if pixel[3]})
    if len(colors) > 255:
        raise ValueError(f'{path} has {len(colors)} colours')
    index = {color: i for i, color in enumerate(colors)}
    clear = len(colors)
    flat = [value for color in colors for value in color] + [255, 0, 255]
    pictures = []
    for frame in frames:
        picture = Image.new('P', frame.size)
        picture.putpalette(flat + [0] * (768 - len(flat)))
        picture.putdata([index[pixel[:3]] if pixel[3] else clear for pixel in frame.getdata()])
        pictures.append(picture.resize((frame.width * scale, frame.height * scale), Image.NEAREST))
    extra = {'transparency': clear, 'disposal': 2} if is_transparent else {'disposal': 1}
    pictures[0].save(path, save_all=True, append_images=pictures[1:], duration=duration, loop=0, optimize=False, **extra)


def save_still(frame, path, scale):
    frame.resize((frame.width * scale, frame.height * scale), Image.NEAREST).save(path, optimize=True)
