# Crafting Chain

[English](README.md) · **Português** · [中文](README.zh-CN.md)

Crie uma receita **e cada etapa intermediária de crafting** com uma única tecla, da mesma forma que a cadeia de crafting do
[NotEnoughItems do GTNH](https://github.com/GTNewHorizons/NotEnoughItems). Para Minecraft 1.20.1 (Forge 47),
com [EMI](https://modrinth.com/mod/emi) ou [JEI](https://modrinth.com/mod/jei).

## Como usar

| Ação | O que faz |
| --- | --- |
| **Ctrl+D** sobre um item ou favorito (reatribuível: *Craft with the whole chain*) | Faz o craft uma vez, criando tábuas, gravetos, chapas… necessários no caminho |
| **Ctrl+clique** em um item ou favorito | O mesmo que Ctrl+D |
| Segure **Shift** também | Faz o craft até completar um pack inteiro |
| **Shift+A** sobre um item ou receita | Adiciona à lista da cadeia de crafting (painel no topo da tela) |
| **Shift+C** | Faz o craft de toda a lista em ordem de uma vez; um clique soa quando termina |
| Clique direito em uma entrada da lista | Remove da lista |

Passar o mouse sobre a lista mostra o que ela produz, o que está faltando e o que sobra, como o grupo de favoritos do GTNH.

- **Favoritos do EMI com receita** (favoritar uma receita na tela de receitas) são feitos com aquela receita exata, e
  suas receitas favoritadas são usadas primeiro para os itens intermediários, como as receitas de um grupo de favoritos do GTNH.
- Os itens vêm do seu inventário e dos contêineres que outros mods registram como fontes. O TypeOmega Core registra os
  cinco lados da sua Crafting Station enquanto a estação estiver aberta.
- **Itens encantados nunca são usados.**
- Quando algo está faltando nada é fabricado, e o chat lista cada item base ausente ("Missing: 5× Iron Ingot,
  2× Oak Log").
- Apenas receitas de bancada de trabalho são encadeadas (incluindo receitas de ferramentas como as do GregTech). Máquinas não são.

## Como funciona

O cliente apenas informa o que fabricar. O servidor planeja toda a cadeia em uma cópia dos itens, testa as receitas que
fazem cada ingrediente faltante (favoritas primeiro, no máximo 8 níveis de profundidade e 20.000 tentativas de receita, nunca com limite de tempo), e
só inicia quando toda a cadeia fecha. Em seguida, ele fabrica uma etapa por vez na grade aberta (ou em uma grade oculta
quando nenhuma estiver aberta), para que você acompanhe cada passo. Sobras (baldes, ferramentas do GregTech danificadas) voltam para
o estoque, para que uma ferramenta possa ser reutilizada na etapa seguinte.

## Para autores de mods: fontes extras

Envie uma mensagem IMC; nenhuma dependência de compilação é necessária:

```java
InterModComms.sendTo("craftingchain", "sources",
        () -> (Function<ServerPlayer, List<IItemHandler>>) player ->
                player.containerMenu instanceof MyMenu menu ? menu.sideHandlers() : List.of());
```

## Compilação

`./gradlew build` (Java 17). GameTests: `./gradlew runGameTestServer`.

## Licença

LGPL-3.0-or-later ([LICENSE](LICENSE), [COPYING](COPYING)). Veja [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES.md).
