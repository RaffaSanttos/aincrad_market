package io.github.raffasanttos.aincradmarket;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/** config/aincradmarket-common.toml */
public final class Config {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue BUY_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue SELL_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue CRAFT_CREDIT;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> LEVEL_BANDS;
    public static final ForgeConfigSpec.BooleanValue MODDED_RECIPE_TYPES;
    public static final ForgeConfigSpec.LongValue ENCHANT_BONUS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> RARITY_BONUS;
    public static final ForgeConfigSpec.DoubleValue REPAIR_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue REPAIR_ANY_CLERK;
    public static final ForgeConfigSpec.BooleanValue SHOW_TOOLTIP;
    public static final ForgeConfigSpec.BooleanValue EMC_CONVERSION;
    public static final ForgeConfigSpec.DoubleValue EMC_RATE;
    public static final ForgeConfigSpec.BooleanValue MERCHANT;
    public static final ForgeConfigSpec.DoubleValue MERCHANT_CHANCE;
    public static final ForgeConfigSpec.IntValue MERCHANT_OFFERS;
    public static final ForgeConfigSpec.LongValue MERCHANT_MIN_VALUE;
    public static final ForgeConfigSpec.LongValue MERCHANT_MAX_VALUE;
    public static final ForgeConfigSpec.DoubleValue MERCHANT_MIN_DISCOUNT;
    public static final ForgeConfigSpec.DoubleValue MERCHANT_MAX_DISCOUNT;
    public static final ForgeConfigSpec.BooleanValue VANGUARD_COL;
    public static final ForgeConfigSpec.LongValue VANGUARD_COL_PER_COIN;
    public static final ForgeConfigSpec.DoubleValue COIN_DROP_CHANCE;
    public static final ForgeConfigSpec.DoubleValue COIN_DROP_PER_HEALTH;
    public static final ForgeConfigSpec.DoubleValue COIN_DROP_ELITE;
    public static final ForgeConfigSpec.DoubleValue COIN_DROP_BOSS;
    public static final ForgeConfigSpec.IntValue STORAGE_MAX_LINKS;
    public static final ForgeConfigSpec.IntValue STORAGE_GROUP_LIMIT;
    public static final ForgeConfigSpec.BooleanValue STORAGE_LOAD_CHUNKS;
    public static final ForgeConfigSpec.BooleanValue SAFE_COLONIES;
    public static final ForgeConfigSpec.BooleanValue PROGRESSION;
    public static final ForgeConfigSpec.DoubleValue XP_BASE;
    public static final ForgeConfigSpec.DoubleValue XP_EXPONENT;
    public static final ForgeConfigSpec.DoubleValue KILL_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue VANILLA_XP_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue PASSIVE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue ELITE_HEALTH;
    public static final ForgeConfigSpec.DoubleValue ELITE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue BOSS_MULTIPLIER;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> BOSSES;
    public static final ForgeConfigSpec.DoubleValue FIRST_CLEAR_LEVELS;
    public static final ForgeConfigSpec.DoubleValue PARTY_RADIUS;
    public static final ForgeConfigSpec.DoubleValue PARTY_SHARE;
    public static final ForgeConfigSpec.BooleanValue MIGRATE_VANILLA;
    public static final ForgeConfigSpec.IntValue ATTRIBUTE_POINTS_PER_LEVEL;
    public static final ForgeConfigSpec.IntValue SKILL_POINTS_PER_LEVEL;
    public static final ForgeConfigSpec.IntValue TRANSCENDENCE_LEVEL;
    public static final ForgeConfigSpec.DoubleValue TREE_XP_MULTIPLIER;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> SOFT_CAPS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ATTRIBUTE_EFFECTS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> WEAPON_REQUIREMENTS;
    public static final ForgeConfigSpec.DoubleValue AUTO_STRENGTH_PER_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue PENALTY_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue PENALTY_SPEED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("prices");
        BUY_MULTIPLIER = b.comment("Preço de compra = valor x este número")
                .defineInRange("buyMultiplier", 1.0, 0.01, 100.0);
        SELL_MULTIPLIER = b.comment("Preço de venda = valor x este número. Mantenha menor que o de compra, ou vira lucro infinito")
                .defineInRange("sellMultiplier", 0.9, 0.0, 100.0);
        CRAFT_CREDIT = b.comment("Desconto pelos materiais: os ingredientes da receita (bancada) que você já tem no inventário",
                        "pagam parte do item, pelo valor de mercado de cada um, e são gastos na compra")
                .define("craftCredit", true);
        LEVEL_BANDS = b.comment("Nível de jogador exigido para COMPRAR, por faixa de valor: \"valorMáximo=nível\".",
                        "Itens acima da última faixa usam o nível dela. Vender não tem trava.")
                .defineList("levelBands", List.of("2048=0", "8192=10", "32768=20", "131072=30", "9223372036854775807=40"),
                        o -> o instanceof String s && s.matches("\\d+=\\d+"));
        b.pop();

        b.push("values");
        MODDED_RECIPE_TYPES = b.comment("Usar também tipos de receita próprios de outros mods (máquinas etc.).",
                        "Desligado por padrão: algumas máquinas gastam energia ou fluido que a receita não mostra, e o item sairia barato demais.")
                .define("moddedRecipeTypes", false);
        ENCHANT_BONUS = b.comment("Bônus por encantamento, como no ProjectE: este número ÷ peso da raridade × nível.",
                        "Raridade: comum 10, incomum 5, rara 2, muito rara 1. Ex.: Afiação V = 5000/10×5 = 2.500. Maldições não valem nada.")
                .defineInRange("enchantmentBonus", 5000L, 0L, Long.MAX_VALUE / 1000);
        RARITY_BONUS = b.comment("Bônus pela raridade do Apotheosis (itens com afixos e gemas): \"raridade=valor\".",
                        "Gemas encaixadas também contam.")
                .defineList("rarityBonus", List.of("common=256", "uncommon=1024", "rare=4096", "epic=16384", "mythic=65536", "ancient=262144"),
                        o -> o instanceof String s && s.matches("[a-z0-9_:./-]+=\\d+"));
        b.pop();

        b.push("repair");
        REPAIR_MULTIPLIER = b.comment("Conserto = valor do item × parte gasta × este número. 1.0 = o mesmo que o item perdeu de valor")
                .defineInRange("repairMultiplier", 1.0, 0.0, 100.0);
        REPAIR_ANY_CLERK = b.comment("Qualquer atendente conserta. Desligado: só armeiro, ferreiro de armas e ferramenteiro")
                .define("anyClerkRepairs", false);
        b.pop();

        b.push("projecte");
        EMC_CONVERSION = b.comment("Permite /market convertemc: transforma o EMC guardado no ProjectE em Col, uma vez por jogador")
                .define("emcConversion", true);
        EMC_RATE = b.comment("Col por 1 EMC (a escala é a mesma, então 1.0)").defineInRange("emcRate", 1.0, 0.0, 1000.0);
        b.pop();

        b.push("merchant");
        MERCHANT = b.comment("O mercador ambulante do Minecraft também vende itens raros em Col (clique; agachado abre as trocas normais)")
                .define("enabled", true);
        MERCHANT_CHANCE = b.comment("Chance de um mercador ambulante novo trazer ofertas em Col").defineInRange("chance", 1.0, 0.0, 1.0);
        MERCHANT_OFFERS = b.comment("Quantas ofertas ele traz").defineInRange("offers", 5, 1, 12);
        MERCHANT_MIN_VALUE = b.comment("Valor mínimo dos itens oferecidos").defineInRange("minValue", 512L, 1L, Long.MAX_VALUE);
        MERCHANT_MAX_VALUE = b.comment("Valor máximo dos itens oferecidos").defineInRange("maxValue", 65536L, 1L, Long.MAX_VALUE);
        MERCHANT_MIN_DISCOUNT = b.comment("Desconto mínimo (0.2 = 20%)").defineInRange("minDiscount", 0.2, 0.0, 0.95);
        MERCHANT_MAX_DISCOUNT = b.comment("Desconto máximo").defineInRange("maxDiscount", 0.4, 0.0, 0.95);
        b.pop();

        b.push("vanguard");
        VANGUARD_COL = b.comment("Epic Vanguard usa as moedas de Col no lugar da Moeda de Ouro (recrutar, editais e receitas)")
                .define("payRecruitWithCol", true);
        VANGUARD_COL_PER_COIN = b.comment("Quanto vale uma Moeda de Ouro do Vanguard em Col: preços do Vanguard (20 moedas = 2.000 Col)",
                        "e valor das Moedas de Ouro antigas no mercado")
                .defineInRange("colPerGoldCoin", 100L, 1L, 1_000_000L);
        b.pop();

        b.push("coinDrops");
        COIN_DROP_CHANCE = b.comment("Chance de um inimigo comum largar moedas de Col (elites e bosses sempre largam)")
                .defineInRange("chance", 0.35, 0.0, 1.0);
        COIN_DROP_PER_HEALTH = b.comment("Col por ponto de vida máxima do mob (sorteado entre 50% e 150%)")
                .defineInRange("colPerHealth", 0.5, 0.0, 10000.0);
        COIN_DROP_ELITE = b.comment("Multiplicador para elites").defineInRange("eliteMultiplier", 4.0, 0.0, 10000.0);
        COIN_DROP_BOSS = b.comment("Multiplicador para bosses").defineInRange("bossMultiplier", 20.0, 0.0, 10000.0);
        b.pop();

        b.push("storage");
        STORAGE_MAX_LINKS = b.comment("Máximo de blocos ligados ao Cristal de Armazém, por jogador e por dimensão")
                .defineInRange("maxLinks", 100000, 1, Integer.MAX_VALUE);
        STORAGE_GROUP_LIMIT = b.comment("Máximo de blocos ligados de uma vez num clique (parede de gavetas encostadas)")
                .defineInRange("groupLimit", 4096, 1, 100000);
        STORAGE_LOAD_CHUNKS = b.comment("Carregar na hora os chunks dos baús ligados que estão longe (necessário para funcionar de qualquer lugar)")
                .define("loadChunks", true);
        b.pop();

        b.push("colonies");
        SAFE_COLONIES = b.comment("Mobs hostis não nascem sozinhos dentro da área das colônias do MineColonies (todos os chunks reivindicados).",
                        "Os ataques de bárbaros e piratas, os spawners e os mobs que entram andando continuam normais.")
                .define("noHostileSpawns", true);
        b.pop();

        b.push("progression");
        PROGRESSION = b.comment("LV no estilo SAO: nível próprio, sem teto, que nunca cai. Desligado, a trava do mercado volta a usar o XP vanilla")
                .define("enabled", true);
        XP_BASE = b.comment("XP para passar do LV n para o n+1 = base × n^expoente")
                .defineInRange("xpBase", 20.0, 1.0, 1.0E9);
        XP_EXPONENT = b.comment("Expoente da curva. Maior = níveis altos mais difíceis")
                .defineInRange("xpExponent", 1.3, 0.0, 5.0);
        KILL_MULTIPLIER = b.comment("XP por abate = (vida máxima + 2 × armadura) × este número")
                .defineInRange("killMultiplier", 1.0, 0.0, 1000.0);
        VANILLA_XP_MULTIPLIER = b.comment("Todo XP vanilla ganho (minerar, fornalha, pesca, abates, aldeões...) também soma ao LV,",
                        "multiplicado por este número. O XP vanilla continua com o jogador. 0 = só abates dão LV")
                .defineInRange("vanillaXpMultiplier", 10.0, 0.0, 1000.0);
        PASSIVE_MULTIPLIER = b.comment("Multiplicador para mobs que não são inimigos (animais, aldeões...)")
                .defineInRange("passiveMultiplier", 0.2, 0.0, 1000.0);
        ELITE_HEALTH = b.comment("Mob comum com pelo menos esta vida máxima conta como elite")
                .defineInRange("eliteHealth", 100.0, 1.0, 1.0E9);
        ELITE_MULTIPLIER = b.comment("Multiplicador de XP de elites").defineInRange("eliteMultiplier", 3.0, 0.0, 1000.0);
        BOSS_MULTIPLIER = b.comment("Multiplicador de XP de bosses").defineInRange("bossMultiplier", 20.0, 0.0, 1000.0);
        BOSSES = b.comment("Bosses além da tag forge:bosses. Aceita \"mod:*\" e \"mod:prefixo*\"")
                .defineList("bosses", List.of(
                        "minecraft:wither", "minecraft:ender_dragon", "minecraft:warden", "minecraft:elder_guardian",
                        "mowziesmobs:ferrous_wroughtnaut", "mowziesmobs:frostmaw", "mowziesmobs:umvuthi", "mowziesmobs:sculptor",
                        "slu:boss_*",
                        "born_in_chaos_v1:lord_pumpkinhead*", "born_in_chaos_v1:supreme_bonescaller*",
                        "born_in_chaos_v1:lifestealer_true_form", "born_in_chaos_v1:sir_the_headless", "born_in_chaos_v1:krampus"),
                        o -> o instanceof String s && s.matches("[a-z0-9_.-]+:[a-z0-9_./*-]+"));
        FIRST_CLEAR_LEVELS = b.comment("Bônus na primeira vez que o jogador derrota cada tipo de boss, em níveis inteiros de XP (1.0 = um nível)")
                .defineInRange("firstClearLevels", 1.0, 0.0, 100.0);
        PARTY_RADIUS = b.comment("Outros jogadores até esta distância de quem matou também ganham XP")
                .defineInRange("partyRadius", 32.0, 0.0, 512.0);
        PARTY_SHARE = b.comment("Parte do XP que os outros jogadores por perto ganham (0.5 = metade)")
                .defineInRange("partyShare", 0.5, 0.0, 1.0);
        MIGRATE_VANILLA = b.comment("No primeiro login, o LV começa no nível de XP vanilla do jogador (o XP vanilla não é gasto)")
                .define("migrateFromVanilla", true);
        ATTRIBUTE_POINTS_PER_LEVEL = b.comment("Pontos de atributo ganhos a cada LV").defineInRange("attributePointsPerLevel", 1, 0, 1000);
        SKILL_POINTS_PER_LEVEL = b.comment("Pontos gerais de habilidade ganhos a cada LV").defineInRange("skillPointsPerLevel", 1, 0, 1000);
        b.pop();

        b.push("skillTrees");
        TRANSCENDENCE_LEVEL = b.comment("LV que abre a árvore Transcendência").defineInRange("transcendenceLevel", 100, 1, Integer.MAX_VALUE);
        TREE_XP_MULTIPLIER = b.comment("Multiplicador do XP de uso das árvores (proficiência)").defineInRange("treeXpMultiplier", 1.0, 0.0, 1000.0);
        b.pop();

        b.push("attributes");
        SOFT_CAPS = b.comment("Retorno decrescente, como no Dark Souls: \"até=eficiência\". Cada ponto até o primeiro número vale 100%,",
                        "até o segundo vale a eficiência dele etc. \"*\" vale para todo o resto, sem teto.")
                .defineList("softCaps", List.of("20=1.0", "40=0.5", "80=0.25", "*=0.1"),
                        o -> o instanceof String s && s.matches("(\\d+|\\*)=\\d+(\\.\\d+)?"));
        ATTRIBUTE_EFFECTS = b.comment("Efeito de cada ponto efetivo: \"ATRIBUTO|atributo do jogo|operação|valor\".",
                        "Operação: addition (soma), multiply_base ou multiply_total (0.01 = +1%). Atributos de mods ausentes são ignorados.",
                        "Atributos: VIG END VIT FOR DES INT SOR OFI")
                .defineList("effects", List.of(
                        "VIG|minecraft:generic.max_health|addition|1.0",
                        "END|epicfight:staminar|addition|0.5",
                        "END|epicfight:stamina_regen|multiply_base|0.02",
                        "VIT|minecraft:generic.armor|addition|0.5",
                        "VIT|minecraft:generic.armor_toughness|addition|0.1",
                        "VIT|minecraft:generic.knockback_resistance|addition|0.005",
                        "VIT|epicfight:stun_armor|addition|0.2",
                        "FOR|minecraft:generic.attack_damage|addition|0.25",
                        "FOR|epicfight:impact|addition|0.03",
                        "DES|minecraft:generic.attack_speed|multiply_base|0.01",
                        "DES|attributeslib:crit_chance|addition|0.005",
                        "DES|attributeslib:draw_speed|addition|0.01",
                        "DES|epicfight:armor_negation|addition|0.25",
                        "INT|puffish_attributes:magic_damage|multiply_base|0.02",
                        "INT|puffish_attributes:magic_resistance|multiply_base|0.01",
                        "SOR|minecraft:generic.luck|addition|0.1",
                        "SOR|attributeslib:crit_damage|addition|0.01",
                        "SOR|attributeslib:dodge_chance|addition|0.0025",
                        "OFI|puffish_attributes:mining_speed|multiply_base|0.02",
                        "OFI|puffish_attributes:fortune|addition|0.02",
                        "OFI|puffish_attributes:repair_cost|multiply_base|-0.005"),
                        o -> o instanceof String s && s.split("\\|").length == 4);
        WEAPON_REQUIREMENTS = b.comment("Requisitos de arma, como no Dark Souls: \"item ou #tag=ATR:n,ATR:n\". O item nunca é bloqueado:",
                        "sem o requisito, ele perde dano e velocidade. A primeira regra que casar vale.")
                .defineList("weaponRequirements", List.of(
                        "minecraft:iron_sword=FOR:5", "minecraft:diamond_sword=FOR:10,DES:6", "minecraft:netherite_sword=FOR:16,DES:10",
                        "minecraft:iron_axe=FOR:8", "minecraft:diamond_axe=FOR:14", "minecraft:netherite_axe=FOR:20,DES:6",
                        "minecraft:bow=DES:3", "minecraft:crossbow=DES:6,FOR:4", "minecraft:trident=FOR:10,DES:10"),
                        o -> o instanceof String s && s.matches("#?[a-z0-9_.-]+:[a-z0-9_./-]+=[A-Z]{3}:\\d+(,[A-Z]{3}:\\d+)*"));
        AUTO_STRENGTH_PER_DAMAGE = b.comment("Armas sem regra: exige FOR = (dano − 5) × este número. Ex.: arma de 12 de dano pede FOR 14. 0 desliga")
                .defineInRange("autoStrengthPerDamage", 2.0, 0.0, 100.0);
        PENALTY_DAMAGE = b.comment("Sem o requisito: o dano cai esta fração (0.4 = −40%)").defineInRange("penaltyDamage", 0.4, 0.0, 1.0);
        PENALTY_SPEED = b.comment("Sem o requisito: velocidade de ataque e de puxar o arco caem esta fração").defineInRange("penaltySpeed", 0.25, 0.0, 1.0);
        b.pop();

        b.push("client");
        SHOW_TOOLTIP = b.comment("Mostrar o valor em Col no tooltip dos itens").define("showTooltip", true);
        b.pop();

        SPEC = b.build();
    }

    private Config() {}

    /** Nível de jogador para comprar um item deste valor. */
    public static int requiredLevel(long value) {
        int level = 0;
        for (String band : LEVEL_BANDS.get()) {
            String[] p = band.split("=");
            long max;
            try {
                max = Long.parseLong(p[0]);
                level = Integer.parseInt(p[1]);
            } catch (NumberFormatException e) {
                continue;
            }
            if (value <= max) return level;
        }
        return level;
    }
}
