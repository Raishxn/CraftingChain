# Crafting Chain

[English](README.md) · [Português](README.pt-BR.md) · **中文**

一键合成配方**及其所有中间合成步骤**，就像 [GTNH 的 NotEnoughItems](https://github.com/GTNewHorizons/NotEnoughItems) 中的合成链一样。适用于 Minecraft 1.20.1（Forge 47），搭配 [EMI](https://modrinth.com/mod/emi) 或 [JEI](https://modrinth.com/mod/jei)。

## 使用方法

| 操作 | 功能 |
| --- | --- |
| 将鼠标悬停在物品或收藏项上按 **Ctrl+D**（可改键：*Craft with the whole chain*） | 合成一次，并自动制作途中所需的木板、木棍、板材等 |
| 对物品或收藏项按 **Ctrl+左键** | 与 Ctrl+D 相同 |
| 同时按住 **Shift** | 持续合成直到凑满一组 |
| 将鼠标悬停在物品或配方上按 **Shift+A** | 将其添加到合成链列表（屏幕顶部面板） |
| 按 **Shift+C** | 按顺序一次合成整个列表；完成后会有一声点击提示音 |
| 右键点击列表中的条目 | 将其移除 |

悬停在列表上会显示将合成什么、缺少什么以及剩余什么，就像 GTNH 的书签组一样。

- **带配方的 EMI 收藏项**（在配方界面收藏配方）会使用该指定配方进行合成，且制作中间产物时会优先使用你收藏的配方，如同 GTNH 书签组的配方机制。
- 物品来自你的背包以及其他模组注册为来源的容器。TypeOmega Core 会在 Crafting Station 打开时注册其五个侧面。
- **永远不会消耗带有附魔的物品。**
- 当缺少材料时不会进行任何合成，聊天栏会列出所有缺少的基础材料（“Missing: 5× Iron Ingot, 2× Oak Log”）。
- 仅链接工作台配方（包括格雷科技的工具配方等），不包含机器配方。

## 工作原理

客户端只负责告知要合成什么。服务端会在物品副本上规划整条合成链，尝试制作每个缺失材料的配方（优先收藏，最多 8 层深度与 20,000 次配方尝试，不设时间限制），只有当整条合成链完全闭合时才开始执行。随后在打开的合成格中（若未打开则在隐藏合成格中）逐步合成，方便你观察每一步。剩余物（桶、受损的格雷科技工具）会回到物品池中，从而可在下一步中继续使用。

## 模组作者：额外物品来源

发送一条 IMC 消息即可，无需编译期依赖：

```java
InterModComms.sendTo("craftingchain", "sources",
        () -> (Function<ServerPlayer, List<IItemHandler>>) player ->
                player.containerMenu instanceof MyMenu menu ? menu.sideHandlers() : List.of());
```

## 构建

`./gradlew build`（Java 17）。GameTest：`./gradlew runGameTestServer`。

## 许可证

LGPL-3.0-or-later（[LICENSE](LICENSE)、[COPYING](COPYING)）。参见 [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES.md)。
