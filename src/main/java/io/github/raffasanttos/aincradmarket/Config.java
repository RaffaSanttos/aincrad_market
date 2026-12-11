package io.github.raffasanttos.aincradmarket;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/** config/aincradmarket-common.toml */
public final class Config {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue BUY_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue SELL_MULTIPLIER;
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
    public static final ForgeConfigSpec.IntValue STORAGE_MAX_LINKS;
    public static final ForgeConfigSpec.IntValue STORAGE_GROUP_LIMIT;
    public static final ForgeConfigSpec.BooleanValue STORAGE_LOAD_CHUNKS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("prices");
        BUY_MULTIPLIER = b.comment("Preço de compra = valor x este número")
                .defineInRange("buyMultiplier", 1.0, 0.01, 100.0);
        SELL_MULTIPLIER = b.comment("Preço de venda = valor x este número. Mantenha menor que o de compra, ou vira lucro infinito")
                .defineInRange("sellMultiplier", 0.9, 0.0, 100.0);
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
        VANGUARD_COL = b.comment("Epic Vanguard: o que faltar de moedas para recrutar pode ser pago em Col (valor da moeda no mercado)")
                .define("payRecruitWithCol", true);
        b.pop();

        b.push("storage");
        STORAGE_MAX_LINKS = b.comment("Máximo de blocos ligados ao Cristal de Armazém, por jogador e por dimensão")
                .defineInRange("maxLinks", 100000, 1, Integer.MAX_VALUE);
        STORAGE_GROUP_LIMIT = b.comment("Máximo de blocos ligados de uma vez num clique (parede de gavetas encostadas)")
                .defineInRange("groupLimit", 4096, 1, 100000);
        STORAGE_LOAD_CHUNKS = b.comment("Carregar na hora os chunks dos baús ligados que estão longe (necessário para funcionar de qualquer lugar)")
                .define("loadChunks", true);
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
