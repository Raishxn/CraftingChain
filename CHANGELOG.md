# Changelog

## 0.3.0 (2026-12-01)

- Chains are crafted step by step, like GTNH's NEI: the inputs of each step go into the open crafting grid (the
  Crafting Station, a crafting table, or the 2x2 inventory grid when the step fits), the result shows for half a
  second, then it is taken and the next step starts. The action bar counts the steps.
- The chain still starts only when the whole plan closes. If something it needs is moved while it runs, it stops
  there and keeps what it already crafted.
- A new chain waits until the running one ends.

## 0.2.1 (2026-12-01)

- A crafted chain no longer replays its steps on the crafting grid. The items were already crafted, so the replay
  looked like the chain was still working. As GTNH's NEI does when its autocraft ends, it now only plays a click.

## 0.2.0 (2026-11-30)

- Crafting chain list, after the "Crafting Chain" bookmark group of GTNH's NEI: **Shift+A** over an item or a
  recipe adds it; a panel at the top of inventory screens shows the list, and its tooltip lists the results, the
  missing items and the remainders, worked out on the server without spending anything. **Shift+C** crafts the whole
  list in order (all or nothing); a right click takes an entry out.
- A crafted chain is played on the open crafting grid (crafting table or any 3x3 crafting station): each step's
  items appear in the grid and its result in the result slot. Only drawing: the items are already crafted, so
  closing the screen loses nothing. Ctrl+D shows its steps the same way.
- Network protocol 2 (client and server must both have 0.2.0).

## 0.1.0 (2026-10-11)

First release.

- Ctrl+D or Ctrl+click on an item or favorite in EMI or JEI crafts it with every intermediate crafting step; with
  Shift, a full stack.
- EMI favorites with a recipe are crafted with that recipe and are used first for intermediate items.
- Crafts from the player's inventory and from containers other mods register over IMC (`craftingchain:sources`).
- Never uses enchanted items; lists every missing base item when the chain can't close.
- Planning is limited by depth (8) and recipe attempts (20,000), not by time.
- English, Brazilian Portuguese and Simplified Chinese.
