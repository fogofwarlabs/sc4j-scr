# Game memory for external programs

**English** | [한국어](control-memory.ko.md)

An external program that controls the runtime with `--control <port>` reads and writes the state of a game through the object `memory`. The addresses are those of the classic StarCraft memory layout, which EUD maps use. SC4J serves this layout in every game, with or without EUD triggers.

- [Rules](#rules)
- [Refused reads](#refused-reads)
- [Writes](#writes)
- [Writes in a LAN game](#writes-in-a-lan-game)
- [Players](#players)
- [Unit type counters](#unit-type-counters)
- [Units](#units)
- [Triggers](#triggers)
- [Game](#game)
- [View and input](#view-and-input)

The tables list only the regions that a program usually needs.

## Rules

| Item | Rule |
|---|---|
| Address | unsigned 32-bit, `0x00000000` through `0xFFFFFFFF` |
| Byte order | little-endian |
| Types | BYTE (1 byte), WORD (2 bytes), DWORD (4 bytes). Unsigned, if the table does not say signed |
| Alignment | a read may start at any address. SC4J reads the aligned DWORDs that contain the bytes. The same applies to a write |
| Map position | pixels from the upper left corner of the map; a tile is 32 pixels |
| Player | slots 0 through 11. Slots 0 through 7 play; slot 11 is neutral |
| Pointer | the address of a unit ([Units](#units)), or 0 for none |
| Limits | one read or write has at most 1,048,576 bytes; a search pattern has 1 through 4,096 bytes |
| Access | reads in every game, writes in a single-player game and in a held LAN game ([Writes](#writes)) |

The state of the game changes only while the game advances and by a write. All reads between two advances without a write return the state of the same frame. The keys at `0x596A18` and the selection of the local player at `0x6284B8` follow the input and can also change between two advances.

## Refused reads

If the bytes of a read are not all readable, the read fails with the first address that cannot be read and one of these reasons:

| Reason | Meaning |
|---|---|
| `eudFailure` | an EUD trigger cannot access the address. A map that does so ends with an EUD error |
| `unsupported` | SC4J does not serve the memory at the address |

- Some fields of a unit entry are an `eudFailure` ([Units](#units)). Read a unit field by field, not the entry as a whole.
- In a game with EUD triggers, the memory of the triggers and of the open archives is `unsupported` until the first of these triggers runs. In a game without EUD triggers, the memory of the triggers is always `unsupported`. As long as it is, the addresses without a region from `0x191943C8` on are `unsupported` too, and not an `eudFailure`.
- Before the first tick, the keys and the mouse buttons ([View and input](#view-and-input)) are `unsupported`.
- In a mod that adds its own EUD memory, this memory and every other address without a region are `unsupported`, and not an `eudFailure`, until the first EUD trigger of the game runs.
- A search skips the memory that cannot be read.

## Writes

| Function | Writes |
|---|---|
| `memory.write(address, value)` | one DWORD at any address; the value is an integer from -2,147,483,648 through 4,294,967,295 |
| `memory.writeBytes(address, bytes)` | 1 through 1,048,576 bytes from a `Uint8Array` or an array of integers from 0 through 255 |

A write has the effect of Set Deaths actions of an EUD trigger on the aligned DWORDs that contain the bytes. It changes the values in the memory and runs no action of the game. For example, a write of 0 hit points does not kill a unit at once, and a changed unit type counter creates no unit.

All addresses are checked before the first byte is stored. A refused write fails with one of these reasons and, except for `noGame`, the first address that was not written:

| Reason | Meaning |
|---|---|
| `eudFailure` | an EUD trigger cannot access the address |
| `unsupported` | SC4J does not serve the memory at the address, or does not support the value there |
| `readOnly` | the address ignores writes |
| `gameNotWritable` | the game is a replay, or one of its ticks runs. For network games also the cases in [Writes in a LAN game](#writes-in-a-lan-game) |
| `noGame` | no game runs, or the running game has ended |

- A listener of `control.on("tick")` runs within the tick, so a write in it is `gameNotWritable`. Write between two advances.
- If the game refuses a value, the write ends there with `unsupported`, and the bytes before the address stay written.
- A field can be shorter than its DWORD without another field after it, such as the BYTE `0x640B58`. The remaining bytes of the DWORD are `readOnly`: write such a field with `writeBytes` in its own length.
- A DWORD of a unit entry can have no value for the type of the unit. Its bytes read 0 and are `readOnly`.
- A write of the DWORD `0xE0` of a unit entry also stores its value in the next DWORD.
- The keys, the pointer, the mouse buttons and the position of the view follow the input, which replaces written values. The keys `0x596A48` through `0x596A53`, among them the digits, are `readOnly`. `view.centerOn` moves the view.
- The results of the players at `0x58D700` decide the end of the game. A later write of 0 does not undo it.
- A wrong link in the memory of the triggers can form a cycle. The game then ends with the reason `stalled` when the `tickTimeLimit` of the advance is reached.

In a game without EUD triggers, the first write creates the EUD memory of the game, which changes the state hash also apart from the written values. In a game with EUD triggers, the first pass of the triggers, in the second tick, creates it. Advance such a game by two ticks before the first write; an earlier write creates the memory from the state at that time, also if the write is then refused as `unsupported`. Reads do not change the state hash. Games with equal starts, inputs and writes at equal ticks have equal state hashes.

A replay and a saved game do not contain the writes. A replay of a written game can run differently. A saved game keeps the written values only as far as its format holds them.

## Writes in a LAN game

A write changes only the game of the client that runs it. The games of a LAN game stay equal if every client does the same writes in the same order at the same tick:

1. Hold every client at the same tick. An advance that ends with the reason `ticks` leaves the client between two ticks.
2. Do the same writes on every client.
3. Advance all clients.

Every client of the game must be controlled. A client without a control does not do the write.

In a network game, a write is also `gameNotWritable` in these cases:

| Case | Meaning |
|---|---|
| the game is not held | it runs after `Game.resume` |
| an advance runs | the clients would do the write at different ticks |
| the next tick has begun | the client was stopped while it waited for the turns of the other players, for example by the `timeLimit` of an advance. It has already taken values for the comparison with the other clients. Advance all clients to the same later tick first |
| the game can restore an earlier state | the network session uses rollback. A restored state does not contain the write |

The view, the selection of the local player, the keys and the message lines belong to one client. Their values can differ between the clients, so do not calculate a written value from them.

If the clients write different values, their games differ from that tick on. `Game.desynced` reports a difference only in the values that the LAN protocol compares, among them the minerals and gas of the players and the type, position, hit points, shields and energy of the units. `sharedStateHash` of `Game.getStateHash` covers more: compare it after the writes. It leaves out the memory of the triggers, such as switches, death and kill counts, locations and timers, because triggers of a map can keep values there that differ between the clients. Compare such values by reading them on every client.

## Players

Each table has one value for every player, in the order of the slots: address = table + slot × size of the value.

| Address | Type | Players | Value |
|---|---|---|---|
| `0x57F0F0` | signed DWORD | 12 | minerals |
| `0x57F120` | signed DWORD | 12 | gas |
| `0x57F150` | DWORD | 12 | gas gathered in the game |
| `0x57F180` | DWORD | 12 | minerals gathered in the game |
| `0x57F1B4` | BYTE | 12 | type: 0 none, 1 computer, 2 human, 3 rescue passive, 4 rescue active, 7 neutral, 8 closed, 10 left |
| `0x57F1C0` | BYTE | 12 | race: 0 Zerg, 1 Terran, 2 Protoss |
| `0x57F1EC` | DWORD | 12 | shared vision, one bit for each player |
| `0x57F21C` | DWORD | 8 | colour |
| `0x582144` | DWORD | 12 | Zerg supply provided |
| `0x582174` | DWORD | 12 | Zerg supply used |
| `0x5821A4` | DWORD | 12 | Zerg supply maximum |
| `0x5821D4` | DWORD | 12 | Terran supply provided |
| `0x582204` | DWORD | 12 | Terran supply used |
| `0x582234` | DWORD | 12 | Terran supply maximum |
| `0x582264` | DWORD | 12 | Protoss supply provided |
| `0x582294` | DWORD | 12 | Protoss supply used |
| `0x5822C4` | DWORD | 12 | Protoss supply maximum |
| `0x5822F4` | signed DWORD | 12 | custom score |
| `0x58D700` | BYTE | 8 | result: 0 playing, 1 dropped, 2 defeat, 3 victory, 5 draw |
| `0x58D720` | 2 WORDs | 8 | start location, X and Y |

The supply values count half units of supply: 400 is a supply of 200.

These tables have one row of values for every player:

| Address | Type | Row | Value |
|---|---|---|---|
| `0x58D634` | BYTE | 12 | alliance of the row's player with each player: 0 enemy, 1 ally, 2 allied victory |
| `0x58CF44` | BYTE | 24 | 1 if the technology 0 through 23 is researched |
| `0x58F140` | BYTE | 20 | 1 if the technology 24 through 43 is researched |
| `0x58D2B0` | BYTE | 46 | level of the upgrade 0 through 45 |
| `0x58F32C` | BYTE | 15 | level of the upgrade 46 through 60 |

The names, forces and IDs of the players are in 12 records of 36 bytes from `0x57EEE0`:

| Offset | Type | Value |
|---|---|---|
| `0x00` | DWORD | slot |
| `0x04` | DWORD | ID |
| `0x08` | BYTE | type |
| `0x09` | BYTE | race |
| `0x0A` | BYTE | force |
| `0x0B` | 25 BYTEs | name, zero-terminated |

## Unit type counters

Each table has 228 × 12 DWORDs: address = table + (unit type × 12 + slot) × 4.

| Address | Value |
|---|---|
| `0x582324` | units of the type, unfinished ones included |
| `0x584DE4` | completed units of the type |
| `0x5878A4` | units of the type that the player killed |
| `0x58A364` | units of the type that the player lost (the deaths of the Deaths condition) |

## Units

| Address | Type | Value |
|---|---|---|
| `0x59CCA8` | 1,700 × 336 BYTEs | unit table |
| `0x6283F0` | DWORD | number of used entries |
| `0x628428` | pointer | first hidden unit, such as a worker inside a gas building |
| `0x628430` | pointer | first active unit |
| `0x628434` | pointer | first map revealer |
| `0x6283F8` | 12 pointers | first unit of each player |
| `0x6284B8` | 12 pointers | units that the local player has selected |
| `0x6284E8` | 8 × 12 pointers | units that each player has selected |

The unit table contains every unit only in a game with a limit of 1,700 units: a map with EUD triggers, a game created without extended unit limits, or a replay or saved game with this limit. The limit of any other game is 3,400 units. Most units of such a game are not in the table: their pointers are addresses from `0x6283E8`, after the end of the table, and these units cannot be read or written.

To visit the active units, start at the pointer in `0x628430` and continue with the field `0x04` of each entry until it is 0. For the units of one player, start at that player's pointer from `0x6283F8` and continue with the field `0x6C`. The lists of the 12 players together contain every unit. The list of the active units lacks the hidden units, the map revealers and the subunits such as turrets; the map revealers have a list of their own from `0x628434`. An entry that is in none of these lists can contain the values of an earlier unit.

Fields of an entry:

| Offset | Type | Value |
|---|---|---|
| `0x00` | pointer | previous unit of the list |
| `0x04` | pointer | next unit of the list |
| `0x08` | DWORD | hit points × 256 |
| `0x10` | 2 WORDs | destination of the movement, X and Y |
| `0x14` | pointer | target of the movement |
| `0x21` | BYTE | direction, 0 through 255 |
| `0x28` | 2 WORDs | position, X and Y |
| `0x38` | DWORD | current speed |
| `0x4C` | BYTE | player |
| `0x4D` | BYTE | order |
| `0x4E` | BYTE | state of the order |
| `0x55` | BYTE | cooldown of the ground weapon, in frames |
| `0x56` | BYTE | cooldown of the air weapon, in frames |
| `0x57` | BYTE | cooldown of the spell, in frames |
| `0x58` | 2 WORDs | target position of the order, X and Y |
| `0x5C` | pointer | target of the order |
| `0x60` | DWORD | shield points × 256 |
| `0x64` | WORD | unit type |
| `0x68` | pointer | previous unit of the player |
| `0x6C` | pointer | next unit of the player |
| `0x70` | pointer | subunit, such as a turret |
| `0x80` | pointer | connected unit, such as the transport of a loaded unit |
| `0x98` | 5 WORDs | build queue, 228 for an empty place |
| `0xA2` | WORD | energy × 256 |
| `0xA4` | BYTE | place of the build queue in production |
| `0xAC` | WORD | remaining build time, in frames |
| `0xD0` | WORD | remaining resources, for a mineral field or geyser |
| `0xDC` | DWORD | status flags |
| `0xEC` | pointer | unit in production |
| `0x110` | WORD | remaining lifetime, 0 for a unit without a time limit |
| `0x112` | WORD | hit points of the Defensive Matrix × 256 |
| `0x114` | BYTE | timer of the Defensive Matrix |
| `0x115` | BYTE | timer of the Stim Pack |
| `0x116` | BYTE | timer of Ensnare |
| `0x117` | BYTE | timer of Lockdown |
| `0x118` | BYTE | timer of Irradiate |
| `0x119` | BYTE | timer of Stasis Field |
| `0x11A` | BYTE | timer of Plague |
| `0x124` | BYTE | timer of Maelstrom |

A read of these DWORDs of an entry is an `eudFailure`: `0x74`, `0x78`, `0x88`, `0xB0`, `0xB4`, `0xB8`, `0xBC`, `0xF0`, `0xF4`, `0x100`, `0x108`, `0x10C`, `0x130`, `0x134`, `0x138`, `0x13C`, `0x140`, `0x144`, `0x148`.

## Triggers

| Address | Type | Value |
|---|---|---|
| `0x58D6F4` | DWORD | countdown timer, in seconds |
| `0x58D6F8` | DWORD | elapsed time of the Elapsed Time condition, in game seconds |
| `0x58DC40` | 32 BYTEs | switches 0 through 255. Switch `n` is bit `n mod 8` of byte `n / 8`; 1 is set |
| `0x58DC60` | 255 × 20 BYTEs | locations 0 through 254 |

Fields of a location:

| Offset | Type | Value |
|---|---|---|
| `0x00` | DWORD | left |
| `0x04` | DWORD | top |
| `0x08` | DWORD | right |
| `0x0C` | DWORD | bottom |
| `0x10` | WORD | number of the name in the map strings |
| `0x12` | WORD | elevation flags |

## Game

| Address | Type | Value |
|---|---|---|
| `0x57F1B0` | DWORD | slot of the local player |
| `0x57F1D4` | 2 WORDs | width and height of the map, in tiles |
| `0x57F1DC` | WORD | tileset |
| `0x57F23C` | DWORD | frame counter; stops while the game is paused |
| `0x640B58` | BYTE | next line for a message |
| `0x640B60` | 13 × 218 BYTEs | message lines, each zero-terminated |

While a trigger pauses the game (Pause Game), the ticks go on and the triggers run in them, but the units do not move and the frame counter stops. The number of ticks that an advance ran can therefore be higher than the change of the frame counter.

## View and input

The view, the pointer and the mouse buttons have the values that were set before the last tick.

| Address | Type | Value |
|---|---|---|
| `0x62848C` | DWORD | X of the left edge of the view on the map |
| `0x6284A8` | DWORD | Y of the upper edge of the view on the map |
| `0x57F1D0` | 2 WORDs | the same position in tiles, X and Y |
| `0x6CDDC4` | DWORD | X of the pointer on the game screen |
| `0x6CDDC8` | DWORD | Y of the pointer on the game screen |
| `0x6CDDC0` | WORD | pressed mouse buttons, a sum of: `0x02` left, `0x08` right, `0x20` middle |
| `0x596A18` | 255 BYTEs | keys, in the order of the Windows virtual-key codes: 1 pressed, 0 released |
