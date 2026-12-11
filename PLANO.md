# Mercado de Aincrad: plano do mod

Nome provisório: **Aincrad Market** (modid `aincradmarket`).
Objetivo: substituir o ProjectE por uma economia que faça sentido dentro do mundo.

Este mod é separado do Aincrad UI. O HUD continua funcionando sozinho. O mercado é opcional e, quando os dois estão juntos, conversam entre si.

> **Revisão de 2026-12-11.** O plano foi simplificado com as decisões do usuário:
> - Saem as moedas físicas, os andares, o preço dinâmico, o estoque, a separação entre loja do sistema e loja do jogador, os clientes NPC, as avaliações, o salário do atendente e, por enquanto, os contratos.
> - O que saiu está no fim do arquivo, em "Ideias guardadas".

---

## 1. O que o mercado resolve

| Uso hoje no ProjectE | No mercado |
|---|---|
| Blocos básicos em quantidade para a MineColonies | Compra no Balcão do Mercado, sem limite de estoque: dura enquanto houver saldo |
| Materiais de valor para equipamento | Também no balcão, mas itens caros exigem um nível de jogador mínimo |
| Repor equipamento que quebrou | Comprar de novo no balcão (o Ferreiro, com conserto, fica para depois) |

Não existe tabela de transmutação nem coletor: o saldo só cresce vendendo o que você conseguiu no mundo.

---

## 2. Col é só o nome do saldo

- O **Col** é o saldo do jogador, guardado no servidor e sincronizado com o cliente. **Não há moeda física.**
- A `gold_coin` do Epic Vanguard é um item como outro qualquer. O valor dela sai da receita: 2 barras de ouro = 2 × 2.048 = **4.096 Col**. Não precisa de câmbio especial.
- Com o Aincrad UI instalado, o saldo aparece no HUD e no painel Status (fase 3).

---

## 3. Valores: o cálculo do ProjectE

### 3.1 Escala (aprendida do ProjectE)

A escala é a mesma do EMC, então os números ficam familiares:

| Item | Valor (Col) |
|---|---|
| Pedregulho, terra | 1 |
| Tábua | 8 |
| Tora | 32 |
| Barra de ferro | 256 |
| Barra de ouro | 2.048 |
| Pérola do Ender | 1.024 |
| Diamante | 8.192 |
| Esmeralda | 16.384 |
| Sucata de netherite | 12.288 |

Os valores base (sementes) vêm do `defaults.json` do ProjectE, que tem licença MIT, com crédito no mod: 195 valores, mais as conversões especiais (blindagem de malha, concreto, bigornas gastas…).

### 3.2 Cálculo

1. **Sementes:** valores fixos para matérias-primas, itens e tags (`#forge:ingots/iron`). Valem os valores base mais os personalizados.
2. **Propagação pelas receitas:** crafting, fornalha (todas as variantes), cortador de pedra, mesa de ferraria e as conversões especiais.
   - Valor da saída = soma das entradas ÷ quantidade produzida.
   - Itens que voltam na grade, como baldes, são descontados.
   - Ingrediente com várias opções usa a mais barata.
   - Quando há várias receitas para o mesmo item, vale a mais barata.
   - Resultado abaixo de 1 = sem valor.
3. **Item sem valor não é negociado.** O `/market missing` lista o que ficou sem valor.
4. **Item gasto** vale proporcionalmente menos.

**Encantamentos e afixos do Apotheosis:** cada encantamento soma 5.000 ÷ peso da raridade × nível (como no ProjectE; maldições não valem). A raridade do Apotheosis (`affix_data.rarity`) e as gemas encaixadas somam um bônus fixo por raridade. Tudo configurável.

### 3.3 Comandos (como o `/projecte setEMC`)

| Comando | O que faz |
|---|---|
| `/market value [item]` | Valor do item (por padrão, o da mão) |
| `/market setvalue <valor> [item]` | Define ou muda o valor. Fica salvo em `config/aincradmarket/custom_values.json` e tudo é recalculado (op). |
| `/market removevalue [item]` | Tira o valor: o item deixa de ser negociado (op) |
| `/market resetvalue [item]` | Volta ao valor calculado (op) |
| `/market reload` | Recalcula tudo (op) |
| `/market missing` | Quantos itens estão sem valor, com a lista salva em `config/aincradmarket/missing.txt` |
| `/market import projecte` | Copia os valores personalizados do ProjectE (`config/ProjectE/custom_emc.json`) para os nossos. Como a escala é a mesma, a cópia é 1:1. (op) |

### 3.4 Compra e venda

| | Proposta | Configurável |
|---|---|---|
| Compra | valor × 1,00 | sim |
| Venda | valor × 0,90 | sim |

A diferença é pequena, mas a venda nunca paga mais que a compra. Assim não existe ciclo de lucro: comprar e revender, ou craftar e revender, nunca rende mais do que custou.

### 3.5 Trava por nível

- Itens caros exigem **nível de jogador** para comprar. É o nível de experiência, o mesmo LV do HUD.
- O nível exigido sai do valor do item, por faixas configuráveis:

| Valor | Nível mínimo |
|---|---|
| até 2.048 | 0 |
| até 8.192 | 10 |
| até 32.768 | 20 |
| até 131.072 | 30 |
| acima disso | 40 |

- **Vender não tem trava.**
- O tooltip mostra o nível exigido.

---

## 4. Onde se negocia

**Balcão do Mercado** (bloco):
- Compra e venda de tudo que tem valor.
- Sem limite de estoque.
- Só abre com um **atendente** ligado: um aldeão do Minecraft, da MCA Reborn ou do More Villagers.
- O atendente não recebe salário.

**Ligar o atendente:**
1. Use a Carta de Contratação no aldeão.
2. Depois use a carta no balcão.

A loja fica aberta enquanto o atendente está vivo e por perto. Com a MCA, o nome do aldeão vira o nome da loja.

**Tela no estilo SAO:**
- Lista com filtro por categoria e preço em Col; o preço fica vermelho quando falta saldo ou nível.
- Painel lateral com o preço, quantidade (1 / 16 / 64 / máx), total, saldo e Comprar.
- Aba Vender: vender itens do inventário, um de cada vez ou "vender tudo deste tipo".

---

## 5. Fases

| Fase | Entrega | Você testa |
|---|---|---|
| **1. Valores** | Motor de valores com as sementes do ProjectE, receitas e conversões; valor e nível no tooltip; os comandos da seção 3.3; importar o ProjectE | Se os valores batem com o seu pack |
| **2. Saldo e balcão** | Col no jogador, Balcão do Mercado, Carta de Contratação, tela de compra e venda, trava por nível | Vender loot e comprar blocos sem o ProjectE |
| **3. Integrações** | Col no HUD e no painel Status do Aincrad UI, avisos, dica "[E] Ver mercadorias", Jade | Tudo junto |
| **4. Depois** | ✔ Encantamentos e afixos com valor; ✔ conserto no balcão com atendente armeiro, ferreiro de armas ou ferramenteiro (aba Consertar); e o que for decidido das ideias guardadas | Remover o ProjectE |

---

## 6. Ideias guardadas (fora por decisão, para pensar mais tarde)

- Preço que sobe e desce com oferta e procura.
- Contratos de fornecimento, com entrega no armazém da MineColonies.
- Lojas de jogador com clientes NPC e avaliações.
- Andares e cidades com especialidades.
- Moedas físicas.
- Cristal do Mercado para acesso remoto.
- ✔ Mercador ambulante (feito: o mercador do Minecraft traz ofertas raras em Col).
- ✔ Conversão do EMC guardado do jogador em Col (feito: /market convertemc, uma vez).
- ✔ Recrutar guerreiros do Epic Vanguard com Col (feito: o que faltar de moedas sai do saldo).
- ✔ Cristal de Armazém (feito): abre de qualquer lugar da dimensão os inventários ligados pelo próprio jogador (como o baú do Ender), até 100.000 blocos; clique liga a parede encostada, agachado liga um bloco só.
