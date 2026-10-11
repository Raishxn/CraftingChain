# Changelog

## 0.1.0 (2026-10-11)

First release.

- Ctrl+D or Ctrl+click on an item or favorite in EMI or JEI crafts it with every intermediate crafting step; with
  Shift, a full stack.
- EMI favorites with a recipe are crafted with that recipe and are used first for intermediate items.
- Crafts from the player's inventory and from containers other mods register over IMC (`craftingchain:sources`).
- Never uses enchanted items; lists every missing base item when the chain can't close.
- Planning is limited by depth (8) and recipe attempts (20,000), not by time.
- English, Brazilian Portuguese and Simplified Chinese.
