"""Gera as árvores de habilidade do Aincrad Market (formato próprio, lido por progression/skills/TreeDefs).

Saída: src/main/resources/data/aincradmarket/skill_trees/<árvore>.json
Rode de novo depois de mudar qualquer árvore aqui:  python tools/gen_skill_trees.py

Cada árvore é um conjunto de ramos que saem da raiz. Um ramo é uma lista de nós em sequência:
cada nó depende do anterior. Os nós "código" do plano (habilidades com lógica própria) entram na Fase 4.

Recompensas:
  attr(id, valor, op)   atributo (op: addition, multiply_base, multiply_total)
  ef(slot, skill)       aprende uma skill do Epic Fight (só aparece com o Epic Fight instalado)
"""
import json
import math
import os
import shutil
import sys

RES = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'data', 'aincradmarket')
ROOT = os.path.join(RES, 'skill_trees')
OLD = os.path.join(RES, 'puffish_skills')
STEP = 34


def attr(attribute, value, op='multiply_base'):
    return {'type': 'attribute', 'attribute': attribute, 'value': value, 'operation': op}


def ef(slot, skill):
    return {'type': 'command',
            'unlock': f'epicfight skill add @s {slot} epicfight:{skill}',
            'lock': f'epicfight skill remove @s {slot} epicfight:{skill}'}


PA = 'puffish_attributes:'


class N:
    """Um nó da árvore."""

    def __init__(self, key, title, desc, icon, rewards, cost=1, frame=None):
        self.key, self.title, self.desc, self.icon = key, title, desc, icon
        self.rewards = rewards
        self.cost = cost
        self.frame = frame

    def is_ef(self):
        return any(r['type'] == 'command' for r in self.rewards)


def efn(key, title, desc, icon, slot, skill, cost=2):
    return N(key, title, desc + f'\nEpic Fight: aprende {skill.replace("_", " ").title()} (slot {slot}).',
             icon, [ef(slot, skill)], cost, frame='challenge')


# ---------------------------------------------------------------- árvores

TREES = {
    'espadachim': {
        'title': 'Espadachim', 'icon': 'minecraft:iron_sword',
        'desc': 'Combate corpo a corpo. Sobe matando com armas de mão.',
        'root': N('postura', 'Postura de Espadachim', '+5% de dano corpo a corpo.', 'minecraft:iron_sword',
                  [attr(PA + 'melee_damage', 0.05)]),
        'branches': [
            [N('lamina', 'Lâmina Afiada', '+10% de dano com espadas.', 'minecraft:diamond_sword', [attr(PA + 'sword_damage', 0.10)]),
             N('lamina2', 'Fio Perfeito', '+15% de dano com espadas.', 'minecraft:netherite_sword', [attr(PA + 'sword_damage', 0.15)], 2),
             efn('swordmaster', 'Mestre das Espadas', 'Domínio total da lâmina.', 'minecraft:golden_sword', 'passive1', 'swordmaster')],
            [N('machado', 'Machado Pesado', '+10% de dano com machados.', 'minecraft:iron_axe', [attr(PA + 'axe_damage', 0.10)]),
             N('machado2', 'Racha-Crânio', '+15% de dano com machados.', 'minecraft:diamond_axe', [attr(PA + 'axe_damage', 0.15)], 2),
             efn('bonebreaker', 'Quebra-Ossos', 'Golpes pesados quebram a defesa.', 'minecraft:bone', 'passive2', 'bonebreaker')],
            [N('ritmo', 'Ritmo de Combate', '+5% de velocidade de ataque.', 'minecraft:feather',
               [attr('minecraft:generic.attack_speed', 0.05)]),
             efn('technician', 'Técnico', 'Esquivas perfeitas recuperam stamina.', 'minecraft:clock', 'passive3', 'technician'),
             efn('adrenaline', 'Adrenalina', 'Lutar alimenta sua stamina.', 'minecraft:blaze_powder', 'passive1', 'adrenaline_fiend')],
            [N('tridente', 'Lança do Mar', '+10% de dano com tridente.', 'minecraft:trident', [attr(PA + 'trident_damage', 0.10)]),
             N('furia0', 'Sangue Quente', '+5% de dano corpo a corpo.', 'minecraft:redstone', [attr(PA + 'melee_damage', 0.05)]),
             efn('berserker', 'Berserker', 'Mais forte quanto menos vida.', 'minecraft:fermented_spider_eye', 'passive2', 'berserker'),
             efn('pillager', 'Saqueador de Fôlego', 'Golpes roubam stamina do alvo.', 'minecraft:sugar', 'passive3', 'stamina_pillager')],
        ],
    },
    'guardiao': {
        'title': 'Guardião', 'icon': 'minecraft:shield',
        'desc': 'Defesa e tanque. Sobe recebendo e bloqueando dano.',
        'root': N('couraca', 'Couraça', '+2 de armadura.', 'minecraft:iron_chestplate', [attr('minecraft:generic.armor', 2, 'addition')]),
        'branches': [
            [efn('guard', 'Guarda', 'Bloqueia com a arma ou o escudo.', 'minecraft:shield', 'guard', 'guard', 1),
             efn('parrying', 'Aparar', 'Bloqueio no tempo certo desvia o golpe.', 'minecraft:iron_sword', 'guard', 'parrying'),
             efn('impact_guard', 'Guarda de Impacto', 'Bloqueia até golpes pesados.', 'minecraft:anvil', 'guard', 'impact_guard', 3)],
            [N('pele', 'Pele Grossa', '+5% de resistência a dano.', 'minecraft:leather', [attr(PA + 'resistance', 0.05)]),
             N('pele2', 'Pele de Pedra', '+8% de resistência a dano.', 'minecraft:stone', [attr(PA + 'resistance', 0.08)], 2),
             efn('adaptive', 'Pele Adaptável', 'Resiste ao tipo de dano que mais recebe.', 'minecraft:turtle_helmet', 'passive1', 'adaptive_skin')],
            [N('coracao', 'Coração de Pedra', '+4 de vida máxima.', 'minecraft:golden_apple', [attr('minecraft:generic.max_health', 4, 'addition')]),
             efn('hypervitality', 'Hipervitalidade', 'Vida alta deixa usar skills sem stamina.', 'minecraft:glistering_melon_slice', 'passive2', 'hypervitality'),
             efn('endurance', 'Resistência', 'Aguenta mais tempo em combate.', 'minecraft:cooked_beef', 'passive3', 'endurance')],
            [N('firmeza', 'Firmeza', '+10% de resistência a repulsão.', 'minecraft:obsidian',
               [attr('minecraft:generic.knockback_resistance', 0.10, 'addition')]),
             N('couraca2', 'Couraça Reforçada', '+2 de armadura e +1 de robustez.', 'minecraft:diamond_chestplate',
               [attr('minecraft:generic.armor', 2, 'addition'), attr('minecraft:generic.armor_toughness', 1, 'addition')], 2),
             efn('vengeance', 'Vingança', 'Revida quem te machucou.', 'minecraft:wither_rose', 'passive1', 'vengeance')],
        ],
    },
    'andarilho': {
        'title': 'Andarilho', 'icon': 'minecraft:leather_boots',
        'desc': 'Mobilidade. Sobe correndo e explorando a pé.',
        'root': N('passos', 'Passos Leves', '+5% de velocidade de corrida.', 'minecraft:leather_boots', [attr(PA + 'sprinting_speed', 0.05)]),
        'branches': [
            [efn('roll', 'Rolamento', 'Esquiva rolando.', 'minecraft:rabbit_foot', 'dodge', 'roll', 1),
             efn('step', 'Passo', 'Esquiva com um passo rápido (troca o Rolamento).', 'minecraft:feather', 'dodge', 'step'),
             efn('emergency', 'Fuga de Emergência', 'Escapa de um golpe certeiro.', 'minecraft:ender_pearl', 'passive2', 'emergency_escape', 3)],
            [N('salto', 'Saltador', '+10% de altura de pulo.', 'minecraft:slime_ball', [attr(PA + 'jump', 0.10)]),
             N('queda', 'Queda Suave', '-20% de dano de queda.', 'minecraft:feather', [attr(PA + 'fall_reduction', 0.20)]),
             efn('ascent', 'Ascensão Fantasma', 'Pulo duplo no ar.', 'minecraft:phantom_membrane', 'mover', 'phantom_ascent', 3)],
            [N('corrida', 'Corredor', '+5% de velocidade de movimento.', 'minecraft:sugar',
               [attr('minecraft:generic.movement_speed', 0.05)]),
             N('corrida2', 'Vento nos Pés', '+8% de velocidade de corrida.', 'minecraft:rabbit_foot', [attr(PA + 'sprinting_speed', 0.08)], 2),
             efn('leap', 'Salto Demolidor', 'Salta e esmaga quem está embaixo (troca a Ascensão).', 'minecraft:tnt', 'mover', 'demolition_leap', 3)],
            [N('montaria', 'Cavaleiro', '+10% de velocidade da montaria.', 'minecraft:saddle', [attr(PA + 'mount_speed', 0.10)]),
             N('montaria2', 'Galope', '+15% de velocidade da montaria.', 'minecraft:golden_horse_armor', [attr(PA + 'mount_speed', 0.15)], 2)],
        ],
    },
    'atirador': {
        'title': 'Atirador', 'icon': 'minecraft:bow',
        'desc': 'Ataque à distância. Sobe matando com arco, besta e tridente arremessado.',
        'root': N('mira', 'Mira', '+5% de dano à distância.', 'minecraft:bow', [attr(PA + 'ranged_damage', 0.05)]),
        'branches': [
            [N('arco', 'Corda Tensa', '+10% de velocidade da flecha do arco.', 'minecraft:string', [attr(PA + 'bow_projectile_speed', 0.10)]),
             N('arco2', 'Arqueiro', '+10% de dano à distância.', 'minecraft:spectral_arrow', [attr(PA + 'ranged_damage', 0.10)], 2),
             N('arco3', 'Olho de Falcão', '+15% de velocidade da flecha do arco.', 'minecraft:spyglass', [attr(PA + 'bow_projectile_speed', 0.15)], 2)],
            [N('besta', 'Mecanismo', '+10% de velocidade do virote.', 'minecraft:crossbow', [attr(PA + 'crossbow_projectile_speed', 0.10)]),
             N('besta2', 'Balestreiro', '+10% de dano à distância.', 'minecraft:tipped_arrow', [attr(PA + 'ranged_damage', 0.10)], 2)],
            [N('frio', 'Sangue Frio', '+5% de resistência a dano à distância.', 'minecraft:snowball', [attr(PA + 'ranged_resistance', 0.05)]),
             N('frio2', 'Caçador Paciente', '+15% de dano à distância.', 'minecraft:arrow', [attr(PA + 'ranged_damage', 0.15)], 3)],
        ],
    },
    'artesao': {
        'title': 'Artesão', 'icon': 'minecraft:iron_pickaxe',
        'desc': 'Coleta e ofício. Sobe minerando, cortando madeira e fabricando.',
        'root': N('ferramentas', 'Mãos Calejadas', '+5% de velocidade de mineração.', 'minecraft:iron_pickaxe', [attr(PA + 'mining_speed', 0.05)]),
        'branches': [
            [N('picareta', 'Minerador', '+10% de velocidade com picareta.', 'minecraft:diamond_pickaxe', [attr(PA + 'pickaxe_speed', 0.10)]),
             N('picareta2', 'Veio Rico', '+0,25 de fortuna.', 'minecraft:diamond', [attr(PA + 'fortune', 0.25, 'addition')], 2),
             N('picareta3', 'Veio Lendário', '+0,5 de fortuna.', 'minecraft:emerald', [attr(PA + 'fortune', 0.5, 'addition')], 3)],
            [N('machado', 'Lenhador', '+10% de velocidade com machado.', 'minecraft:iron_axe', [attr(PA + 'axe_speed', 0.10)]),
             N('machado2', 'Serra Viva', '+15% de velocidade com machado.', 'minecraft:diamond_axe', [attr(PA + 'axe_speed', 0.15)], 2)],
            [N('pa', 'Escavador', '+10% de velocidade com pá.', 'minecraft:iron_shovel', [attr(PA + 'shovel_speed', 0.10)]),
             N('pa2', 'Terraplenagem', '+10% de velocidade para quebrar blocos.', 'minecraft:diamond_shovel', [attr(PA + 'breaking_speed', 0.10)], 2)],
            [N('ferreiro', 'Ferreiro', '-10% no custo de reparo da bigorna.', 'minecraft:anvil', [attr(PA + 'repair_cost', -0.10)]),
             N('ferreiro2', 'Mestre Ferreiro', '-15% no custo de reparo da bigorna.', 'minecraft:smithing_table', [attr(PA + 'repair_cost', -0.15)], 2)],
        ],
    },
    'explorador': {
        'title': 'Explorador', 'icon': 'minecraft:compass',
        'desc': 'Sobrevivência e dungeons. Sobe descobrindo lugares novos e abrindo baús de estruturas.',
        'root': N('folego', 'Fôlego de Viajante', '+10% de regeneração natural.', 'minecraft:compass', [attr(PA + 'natural_regeneration', 0.10)]),
        'branches': [
            [N('cura', 'Corpo Resiliente', '+10% de cura recebida.', 'minecraft:golden_carrot', [attr(PA + 'healing', 0.10)]),
             N('cura2', 'Recuperação', '+15% de regeneração natural.', 'minecraft:glistering_melon_slice', [attr(PA + 'natural_regeneration', 0.15)], 2),
             N('vida', 'Calejado pela Estrada', '+4 de vida máxima.', 'minecraft:golden_apple', [attr('minecraft:generic.max_health', 4, 'addition')], 2)],
            [N('comer', 'Boca Rápida', '+20% de velocidade para comer e beber.', 'minecraft:bread', [attr(PA + 'consuming_speed', 0.20)]),
             N('comer2', 'Banquete', '+30% de velocidade para comer e beber.', 'minecraft:cake', [attr(PA + 'consuming_speed', 0.30)], 2)],
            [N('sorte', 'Faro de Tesouro', '+0,5 de sorte (loot de baús).', 'minecraft:chest', [attr('minecraft:generic.luck', 0.5, 'addition')]),
             N('sorte2', 'Sorte de Aventureiro', '+1 de sorte.', 'minecraft:rabbit_foot', [attr('minecraft:generic.luck', 1.0, 'addition')], 2)],
            [N('magia', 'Proteção Rúnica', '+5% de resistência mágica.', 'minecraft:enchanted_book', [attr(PA + 'magic_resistance', 0.05)]),
             N('magia2', 'Selo Arcano', '+10% de dano mágico.', 'minecraft:amethyst_shard', [attr(PA + 'magic_damage', 0.10)], 2)],
        ],
    },
    'mercador': {
        'title': 'Mercador', 'icon': 'minecraft:emerald',
        'desc': 'Market, Vanguard e companheiros. Sobe comprando e vendendo no mercado.',
        'root': N('lider', 'Líder', '+10% de dano dos seus pets e companheiros.', 'minecraft:emerald', [attr(PA + 'tamed_damage', 0.10)]),
        'branches': [
            [N('lider2', 'Comandante', '+15% de dano dos pets e companheiros.', 'minecraft:iron_horse_armor', [attr(PA + 'tamed_damage', 0.15)], 2)],
            [N('protetor', 'Protetor', '+10% de resistência dos pets e companheiros.', 'minecraft:bone', [attr(PA + 'tamed_resistance', 0.10)]),
             N('protetor2', 'Escudo da Tropa', '+15% de resistência dos pets e companheiros.', 'minecraft:shield', [attr(PA + 'tamed_resistance', 0.15)], 2)],
        ],
    },
    'transcendencia': {
        'title': 'Transcendência', 'icon': 'minecraft:nether_star', 'locked': True,
        'desc': 'A aba para ficar OP. Abre no LV 100 e só usa pontos gerais de LV.',
        'root': N('desperto', 'Despertar', '+10% de dano corpo a corpo, à distância e mágico.', 'minecraft:nether_star',
                  [attr(PA + 'melee_damage', 0.10), attr(PA + 'ranged_damage', 0.10), attr(PA + 'magic_damage', 0.10)], 3,
                  frame='challenge'),
        'branches': [
            [efn('death_harvest', 'Colheita da Morte', 'Matar fortalece o próximo golpe.', 'minecraft:wither_skeleton_skull', 'passive3', 'death_harvest', 5),
             efn('forbidden', 'Força Proibida', 'Usa vida no lugar da stamina.', 'minecraft:crimson_fungus', 'passive2', 'forbidden_strength', 5)],
            [efn('revelation', 'Revelação', 'Abre uma brecha para golpes críticos.', 'minecraft:ender_eye', 'identity', 'revelation', 5),
             efn('meteor', 'Golpe Meteoro', 'Cai do céu esmagando tudo (troca a Revelação).', 'minecraft:fire_charge', 'identity', 'meteor_slam', 5)],
            [N('titan', 'Corpo de Titã', '+10 de vida máxima.', 'minecraft:enchanted_golden_apple', [attr('minecraft:generic.max_health', 10, 'addition')], 4),
             N('titan2', 'Pele Divina', '+10% de resistência a dano.', 'minecraft:netherite_chestplate', [attr(PA + 'resistance', 0.10)], 4)],
            # Cadeia longa de "+1% em tudo": cada versão nova pode estender para gastar pontos acumulados.
            [N(f'ascensao{i}', f'Ascensão {i}', '+1% de dano e +1% de resistência.', 'minecraft:experience_bottle',
               [attr(PA + 'melee_damage', 0.01), attr(PA + 'ranged_damage', 0.01), attr(PA + 'magic_damage', 0.01),
                attr(PA + 'resistance', 0.01)], 2) for i in range(1, 21)],
        ],
    },
}

ORDER = ['espadachim', 'guardiao', 'andarilho', 'atirador', 'artesao', 'explorador', 'mercador', 'transcendencia']
# Categorias que ganham XP próprio pelo uso (o Market manda o XP pela API). Transcendência só usa pontos gerais.
OWN_XP = {k for k in ORDER if k != 'transcendencia'}


def build(key, tree, order):
    nodes = []

    def add(node, x, y, parent=None):
        d = {'id': node.key, 'title': node.title, 'description': node.desc, 'icon': node.icon, 'cost': node.cost,
             'x': int(round(x)), 'y': int(round(y)), 'rewards': node.rewards}
        if parent:
            d['parent'] = parent
        if node.frame:
            d['special'] = True
        if node.is_ef():
            d['requires'] = ['epicfight']
        nodes.append(d)

    add(tree['root'], 0, 0)
    branches = tree['branches']
    n = len(branches)
    for bi, branch in enumerate(branches):
        ang = -math.pi / 2 + 2 * math.pi * bi / n
        prev = tree['root'].key
        for i, node in enumerate(branch, start=1):
            # Ramos longos fazem espiral para não sair da tela.
            r = STEP * (i + 0.5) if len(branch) <= 6 else STEP * (1.5 + i * 0.55)
            a = ang + (0 if len(branch) <= 6 else i * 0.28)
            add(node, r * math.cos(a), r * math.sin(a), parent=prev)
            prev = node.key

    keys = [d['id'] for d in nodes]
    assert len(keys) == len(set(keys)), f'chave repetida em {key}'
    return {'order': order, 'title': tree['title'], 'description': tree['desc'], 'icon': tree['icon'],
            'locked': tree.get('locked', False), 'own_xp': key in OWN_XP, 'nodes': nodes}


def main():
    for d in (ROOT, OLD):
        if os.path.isdir(d):
            shutil.rmtree(d)
    os.makedirs(ROOT)
    total = 0
    for order, key in enumerate(ORDER):
        tree = build(key, TREES[key], order)
        with open(os.path.join(ROOT, key + '.json'), 'w', encoding='utf-8') as f:
            json.dump(tree, f, ensure_ascii=False, indent=1)
        total += len(tree['nodes'])
        print(f'{key}: {len(tree["nodes"])} nós')
    print('total', total)


if __name__ == '__main__':
    sys.exit(main())
