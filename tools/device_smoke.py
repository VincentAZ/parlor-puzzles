#!/usr/bin/env python3
"""Drive the isolated development emulator through the lesson, a move and process death.

Requires adb on PATH. Targets only the development package on an emulator. Use
--reset explicitly for a fresh test install (erases this debug package's test data).
Pieces are moved the way a player moves them: by dragging.
"""
import argparse
import json
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

PACKAGE = 'com.parlor.puzzles.debug'
ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'build/smoke'
SERIAL = None


def adb(*args, binary=False):
    target = ['-s', SERIAL] if SERIAL else ['-e']
    return subprocess.check_output(['adb', *target, *args], text=not binary)


def tree():
    adb('shell', 'uiautomator', 'dump', '/sdcard/parlor-smoke.xml')
    return ET.fromstring(adb('shell', 'cat', '/sdcard/parlor-smoke.xml'))


def tap(text=None, desc=None, prefix=None):
    match = None
    # Compact displays can place tutorial controls below the board. Scroll the
    # outer margin so the gesture cannot drag a puzzle piece.
    for direction in [None] + ['down'] * 4 + ['up'] * 8:
        nodes = list(tree().iter('node'))
        if direction:
            container = next((n for n in nodes if n.get('scrollable') == 'true'), None)
            if container is None:
                break
            left, top, right, bottom = map(int, re.findall(r'\d+', container.get('bounds')))
            x = right - 8
            start, end = (bottom - 80, top + 80) if direction == 'down' else (top + 80, bottom - 80)
            adb('shell', 'input', 'swipe', str(x), str(start), str(x), str(end), '350')
            nodes = list(tree().iter('node'))
        match = next((n for n in nodes if
            (text is not None and n.get('text') == text) or
            (desc is not None and n.get('content-desc') == desc) or
            (prefix is not None and n.get('content-desc','').startswith(prefix))), None)
        if match is not None:
            break
    if match is None:
        raise AssertionError(f'Control not visible: {text or desc or prefix}')
    x1, y1, x2, y2 = map(int, re.findall(r'\d+', match.get('bounds')))
    adb('shell', 'input', 'tap', str((x1+x2)//2), str((y1+y2)//2))


def wait_for(text=None, desc=None, prefix=None, seconds=20):
    """The node once it is on screen; the app can take a moment to open under load."""
    import time
    deadline = time.time() + seconds
    while time.time() < deadline:
        for n in tree().iter('node'):
            if ((text is not None and n.get('text') == text) or
                    (desc is not None and n.get('content-desc') == desc) or
                    (prefix is not None and n.get('content-desc', '').startswith(prefix))):
                return n
        time.sleep(.5)
    raise AssertionError(f'Not shown: {text or desc or prefix}')


def drag(piece, to):
    """Slide a Traffic Jam piece to column/row `to` (0-based), as its description reports it."""
    node = wait_for(prefix=f'Piece {piece},')
    words = node.get('content-desc')
    horizontal = 'horizontal' in words
    row, column, length = map(int, re.search(r'row (\d+), column (\d+), length (\d+)', words).groups())
    x1, y1, x2, y2 = map(int, re.findall(r'\d+', node.get('bounds')))
    cell = ((x2 - x1) if horizontal else (y2 - y1)) / length
    cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
    shift = (to - ((column if horizontal else row) - 1)) * cell
    width = int(re.search(r'(\d+)x\d+', adb('shell', 'wm', 'size').splitlines()[-1]).group(1))
    tx = min(width - 4, int(cx + shift)) if horizontal else cx
    ty = cy if horizontal else int(cy + shift)
    adb('shell', 'input', 'swipe', str(cx), str(cy), str(tx), str(ty), '350')


def moves():
    """The move counter as the player hears it, for example '1 move'."""
    return next((n.get('content-desc') for n in tree().iter('node')
                 if re.fullmatch(r'\d+ moves?', n.get('content-desc', ''))), None)


def screenshot(name):
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / name).write_bytes(adb('exec-out','screencap','-p',binary=True))


def main():
    global SERIAL
    parser = argparse.ArgumentParser()
    parser.add_argument('--serial', help='Isolated emulator serial, for example emulator-5556')
    parser.add_argument('--reset', action='store_true')
    options = parser.parse_args()
    if options.serial and not options.serial.startswith('emulator-'):
        parser.error('--serial must identify an emulator, never a physical device')
    SERIAL = options.serial
    if options.reset:
        adb('shell','pm','clear',PACKAGE)
    adb('shell','am','start','-n',f'{PACKAGE}/com.parlor.puzzles.MainActivity')
    import time
    # A first launch opens on Home; the big button goes straight to the first level.
    wait_for(text='All puzzles')
    screenshot('home.png')
    tap(text='Play')
    # The lesson: move the blocker, then slide the red block out.
    wait_for(text='How to play')
    drag('B', 3); time.sleep(1)
    drag('A', 6)
    wait_for(text='You\u2019ve got it!')
    tap(text='Play')
    levels = json.loads((ROOT / 'app/src/main/assets/levels/traffic-jam.json').read_text())['levels']
    move = levels[0]['reference'][0]
    wait_for(desc='0 moves')
    drag(move['pieceId'], move['to']); time.sleep(1)
    assert moves() == '1 move', moves()
    screenshot('play.png')
    adb('shell','am','force-stop',PACKAGE)
    adb('shell','am','start','-n',f'{PACKAGE}/com.parlor.puzzles.MainActivity')
    wait_for(text='All puzzles')
    tap(text='Continue')
    wait_for(desc='1 move')
    screenshot('restored.png')
    print('PASS: first launch, the two-move lesson, a committed drag and force-stop/resume.')


if __name__ == '__main__':
    main()
