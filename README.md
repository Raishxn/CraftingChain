# Crafting Chain

**English** · [Português](README.pt-BR.md) · [中文](README.zh-CN.md)

Craft a recipe **and every intermediate crafting step** with one key, the way the crafting chain of
[GTNH's NotEnoughItems](https://github.com/GTNewHorizons/NotEnoughItems) does. For Minecraft 1.20.1 (Forge 47),
with [EMI](https://modrinth.com/mod/emi) or [JEI](https://modrinth.com/mod/jei).

## How to use

| Action | What it does |
| --- | --- |
| **Ctrl+D** over an item or a favorite (rebindable: *Craft with the whole chain*) | Crafts it once, making the planks, sticks, plates… it needs on the way |
| **Ctrl+click** on an item or a favorite | Same as Ctrl+D |
| Hold **Shift** too | Crafts until you have a full stack |
| **Shift+A** over an item or a recipe | Adds it to the crafting chain list (panel at the top of the screen) |
| **Shift+C** | Crafts the whole list in order at once; a click sounds when it is done |
| Right click on an entry of the list | Takes it out |

Hovering the list shows what it makes, what is missing and what is left over, like the GTNH bookmark group.

- **EMI favorites with a recipe** (favorite a recipe from the recipe screen) are crafted with that exact recipe, and
  your favorited recipes are used first for the intermediate items, like the recipes of a GTNH bookmark group.
- Items come from your inventory and from the containers that other mods register as sources. TypeOmega Core registers the
  five sides of its Crafting Station while the station is open.
- **Enchanted items are never used.**
- When something is missing nothing is crafted, and the chat lists every missing base item ("Missing: 5× Iron Ingot,
  2× Oak Log").
- Only crafting-table recipes are chained (including tool recipes such as GregTech's). Machines are not.

## How it works

The client only says what to craft. The server plans the whole chain on a copy of the items, tries the recipes that
make each missing input (favorites first, at most 8 levels deep and 20,000 recipe attempts, never a time limit), and
starts only when the whole chain closes. It then crafts one step at a time on the open crafting grid (or a hidden
one when no grid is open), so you can follow each step. Remainders (buckets, damaged GregTech tools) go back to
the pool, so a tool can be used again in the next step.

## For mod authors: extra sources

Send an IMC message; no compile dependency is needed:

```java
InterModComms.sendTo("craftingchain", "sources",
        () -> (Function<ServerPlayer, List<IItemHandler>>) player ->
                player.containerMenu instanceof MyMenu menu ? menu.sideHandlers() : List.of());
```

## Building

`./gradlew build` (Java 17). GameTests: `./gradlew runGameTestServer`.

## License

LGPL-3.0-or-later ([LICENSE](LICENSE), [COPYING](COPYING)). See [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES.md).
