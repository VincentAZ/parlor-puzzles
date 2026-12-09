# Play feel: touch, motion and completion

Version 0.3.0 rebuilt every board around one rule: the player moves the piece itself.
There are no destination lists, no select-then-confirm steps, and no magnifier. The
engine and repository still commit a complete move, its counters and its reversible
history in one transaction; everything on this page is presentation.

## The play screen

Nothing scrolls. A header (back, title, level, pause), a row of counters (moves or
time, the three-star goal, and a progress count where counting by eye is a chore) and
one goal sentence sit above the board; four to six round icon buttons sit below it
(Undo, Redo, Restart, Solution, plus Picture and Photo for Sliding Tiles). The board
takes all the room that is left and sizes its cells to fit, so the whole puzzle is
always visible. On a wide landscape window the board sits beside the controls, and a
separating fold puts the board in one pane and the controls in the other.

An illegal attempt gives the board a short shake with the refusal haptic and sound; no
error text appears. When no move can make progress (Peg Solitaire, Knight's Tour, a
trapped crate in Box Pusher) a small notice floats over the foot of the board and Undo
turns gold.

## How each puzzle is played

| Puzzle | Touch |
| --- | --- |
| Traffic Jam, Block Escape | Drag a block; it follows the finger, stops at blockers, and a soft outline shows where it will rest. The red block leaves through the gap in the tray. A tap makes a block wobble along the way it can go. |
| Sliding Tiles | Tap a tile beside the gap, or drag it. |
| Tower of Hanoi | Drag the top disc to another peg, or tap a peg to lift its disc and tap where it goes. |
| Switch Grid | Tap a lamp. |
| Water Jugs | Fill above, Empty below; drag one jug onto another to pour, or tap one then the other. |
| Pancake Flip | Tap a pancake to flip it with everything above it. The spatula shows under the one being pressed. |
| Box Pusher | Swipe to step and push; tap open floor to walk there; tap an adjacent crate to push it. |
| Peg Solitaire | Drag a peg over its neighbour, or tap a peg and then one of the holes that light up. |
| Queens | Tap a square. A refused square flashes the line of attack that rules it out. |
| Knight's Tour | Tap one of the marked squares. |
| Crossings | Tap travellers to seat them, tap the boat to send it. |

Every piece keeps its accessibility description, and the families whose moves are
drags also expose each legal move as a custom accessibility action.

Because boards now always fit the screen, a cell is no longer guaranteed to be 48 dp
on a small phone with a large board (an 8 × 8 board on a 360 dp wide phone has cells of
about 38 dp). That is the trade for removing the magnifier.

## Motion

Pieces settle with a spring (damping 0.82, stiffness 520): quick, with only a hint of
overshoot. A held piece lifts slightly and its shadow grows. Sliding boards accept a new
touch while a piece is still settling, and a caught piece continues from where it is.
Peg jumps, knight hops and tap-lifted discs travel in a small arc. Crossings passengers
ride the boat across before stepping ashore, and input waits for them.

Reduce motion applies to every board, tutorial and solution: positions change without
travel, hints stop looping, and overlays appear without the entrance bounce. The play
screen also holds motion still while paused, in the background, or under a dialog.

## Learning a puzzle

The first time a puzzle is opened, a two- or three-move lesson runs on a small real
board. A ghost fingertip shows the move; the player makes it. Skip is always available,
nothing in a lesson is scored, and the lesson can be replayed from level select or the
pause menu.

## Completion

A completed attempt is durable before its last piece has landed. The board stays on
screen, and about half a second later (immediately with reduced motion) a results card
rises over it: a title, three stars that land one at a time in step with their chimes,
points, the move or time summary against the goal, and Next level, Replay and Levels.
A newly scored result also releases a single burst of paper confetti. A result reopened
from storage shows its card at once, without the celebration.

## Evidence and limits

See the verification notes in the [free edition](FREE_EDITION.md#verification) page for
what was run for 0.3.0. Emulator runs do not establish frame rate on a slow phone, sound
latency, or comfort with TalkBack or a switch on a physical device.
