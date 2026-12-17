package io.github.raffasanttos.aincradmarket.progression.unique;

import io.github.raffasanttos.aincradmarket.progression.AttributeType;
import io.github.raffasanttos.aincradmarket.progression.Attributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleFunction;

/**
 * Habilidades únicas (Fase 4), no estilo do Just Leveling: cada uma abre quando o atributo dela chega no requisito,
 * fica mais forte conforme o atributo sobe (com o mesmo soft cap dos atributos) e pode ser ligada ou desligada.
 * Não gastam pontos.
 *
 * A ordem é a do pacote de rede (máscara de bits): não reordenar, só acrescentar no fim (máximo 64).
 * O efeito de cada uma fica em {@link UniqueEffects}.
 */
public enum UniqueSkill {
    // ---- Vigor
    SEGUNDO_FOLEGO(AttributeType.VIG, 5, "minecraft:glistering_melon_slice", "Segundo Fôlego",
            e -> "Abaixo de 35% de vida: Regeneração II por " + secs(4 + e * 0.1, 12) + ". Recarga " + secs(cooldown(90, 30, e), 0) + "."),
    CORACAO_DE_LEAO(AttributeType.VIG, 15, "minecraft:golden_apple", "Coração de Leão",
            e -> "Cada abate dá 1 coração de absorção, até " + num(lionHearts(e)) + " corações."),

    // ---- Fôlego
    ESTOMAGO_DE_FERRO(AttributeType.END, 5, "minecraft:rotten_flesh", "Estômago de Ferro",
            e -> "Imune a Fome e Náusea. Comer dá " + pct(ironStomach(e)) + " de saturação a mais."),
    PES_LIGEIROS(AttributeType.END, 10, "minecraft:rabbit_foot", "Pés Ligeiros",
            e -> "Sobe blocos inteiros andando, sem pular."),

    // ---- Vitalidade
    PELE_DE_DIAMANTE(AttributeType.VIT, 8, "minecraft:diamond_chestplate", "Pele de Diamante",
            e -> "Reduz todo dano recebido em " + pct(diamondSkin(e)) + "."),
    ULTIMA_RESISTENCIA(AttributeType.VIT, 20, "minecraft:totem_of_undying", "Última Resistência",
            e -> "Um golpe fatal te deixa com 1 de vida e Resistência IV por 3 s. Recarga " + secs(cooldown(300, 120, e), 0) + "."),

    // ---- Força
    GOLPE_DE_ALMA(AttributeType.FOR, 5, "minecraft:netherite_sword", "Golpe de Alma",
            e -> pct(soulChance(e)) + " de chance de um golpe corpo a corpo causar +" + pct(soulBonus(e)) + " de dano."),
    EXECUCAO(AttributeType.FOR, 12, "minecraft:wither_skeleton_skull", "Execução",
            e -> "+" + pct(execution(e)) + " de dano corpo a corpo em alvos abaixo de 30% de vida."),
    FURIA_BERSERKER(AttributeType.FOR, 20, "minecraft:blaze_powder", "Fúria Berserker",
            e -> "Abaixo de 40% de vida: +" + pct(berserk(e)) + " de dano corpo a corpo."),

    // ---- Destreza
    TIRO_NA_CABECA(AttributeType.DES, 5, "minecraft:skeleton_skull", "Tiro na Cabeça",
            e -> "Projéteis na cabeça causam +" + pct(headshot(e)) + " de dano."),
    OLHO_DE_AGUIA(AttributeType.DES, 12, "minecraft:spyglass", "Olho de Águia",
            e -> "Projéteis ganham +1% de dano por bloco acima de 10, até +" + pct(eagleMax(e)) + "."),
    CONTRA_ATAQUE(AttributeType.DES, 18, "minecraft:shield", "Contra-ataque",
            e -> "Depois de levar um golpe, o próximo ataque em 3 s causa +" + pct(counter(e)) + " de dano."),

    // ---- Inteligência
    MENTE_AFIADA(AttributeType.INT, 5, "minecraft:experience_bottle", "Mente Afiada",
            e -> "+" + pct(sharpMind(e)) + " de XP vanilla (orbes)."),
    VISAO_DE_CAVERNA(AttributeType.INT, 10, "minecraft:ender_eye", "Visão de Caverna",
            e -> "Visão noturna em lugares escuros abaixo do nível do mar."),
    ESTUDIOSO(AttributeType.INT, 18, "minecraft:enchanted_book", "Estudioso",
            e -> "+" + pct(scholar(e)) + " de XP de LV por abate."),

    // ---- Sorte
    DROP_DA_SORTE(AttributeType.SOR, 5, "minecraft:chest", "Drop da Sorte",
            e -> pct(luckyDrop(e)) + " de chance de um monstro largar um item a mais."),
    SAQUE_DE_COL(AttributeType.SOR, 10, "minecraft:gold_nugget", "Saque de Col",
            e -> "Abates rendem Col: " + pct(colLoot(e)) + " do XP de LV do abate."),
    PECHINCHA(AttributeType.SOR, 15, "minecraft:emerald", "Pechincha",
            e -> "Compras no mercado " + pct(bargain(e)) + " mais baratas."),
    BOM_VENDEDOR(AttributeType.SOR, 20, "minecraft:gold_ingot", "Bom Vendedor",
            e -> "Vendas no mercado rendem +" + pct(seller(e)) + "."),

    // ---- Ofício
    FERVOR_DE_MINERADOR(AttributeType.OFI, 5, "minecraft:golden_pickaxe", "Fervor de Minerador",
            e -> "Pressa " + (e >= 30 ? "II" : "I") + " segurando uma ferramenta de coleta."),
    QUEBRA_OBSIDIANA(AttributeType.OFI, 12, "minecraft:obsidian", "Quebra-Obsidiana",
            e -> "Blocos muito duros (obsidiana e afins) quebram " + num(obsidian(e)) + "× mais rápido."),
    CACADOR_DE_TESOUROS(AttributeType.OFI, 20, "minecraft:diamond", "Caçador de Tesouros",
            e -> pct(treasure(e)) + " de chance de um minério largar o drop em dobro (sem Toque Suave)."),

    // ---- 0.8.0: o que faltava para substituir o Just Leveling (ficam no fim por causa da máscara de bits)
    FOLEGO_PROFUNDO(AttributeType.END, 15, "minecraft:turtle_helmet", "Fôlego Profundo",
            e -> "O ar debaixo d'água dura " + num(deepBreath(e)) + "× mais."),
    PASSO_DE_NEVE(AttributeType.VIT, 10, "minecraft:leather_boots", "Passo de Neve",
            e -> "Anda sobre a neve fofa sem afundar e não congela nela. Agache para descer."),
    ANCORA(AttributeType.VIT, 15, "minecraft:shulker_shell", "Âncora",
            e -> "Projéteis de shulker não fazem mais levitar."),
    IMPETO_DO_ARQUEIRO(AttributeType.DES, 8, "minecraft:bow", "Ímpeto do Arqueiro",
            e -> "Acertar uma flecha dá Velocidade II por " + secs(archerSpeed(e), 0) + "."),
    LONGO_ALCANCE(AttributeType.DES, 22, "minecraft:trident", "Longo Alcance",
            e -> "+" + num(attackReach(e)) + " bloco(s) de alcance de ataque."),
    ESSENCIA_DURADOURA(AttributeType.INT, 8, "minecraft:potion", "Essência Duradoura",
            e -> "Poções benéficas que você bebe duram " + pct(potionTime(e)) + " a mais."),
    PASSO_DO_ENDER(AttributeType.INT, 12, "minecraft:ender_pearl", "Passo do Ender",
            e -> "Teleportar com pérola do ender não causa dano."),
    ALQUIMISTA(AttributeType.INT, 20, "minecraft:brewing_stand", "Alquimista",
            e -> "Poções benéficas que você bebe ganham +1 nível."),
    BOLSO_DO_ENDER(AttributeType.INT, 25, "minecraft:ender_chest", "Bolso do Ender",
            e -> "Abre o baú do ender de qualquer lugar com uma tecla (defina em Controles → Aincrad Market)."),
    BRACO_LONGO(AttributeType.OFI, 8, "minecraft:scaffolding", "Braço Longo",
            e -> "+" + num(blockReach(e)) + " bloco(s) de alcance para quebrar e colocar blocos."),
    MAOS_HABILIDOSAS(AttributeType.OFI, 15, "minecraft:crafting_table", "Mãos Habilidosas",
            e -> pct(craftRefund(e)) + " de chance de um craft devolver um dos ingredientes (receitas com 2 ou mais ingredientes diferentes).");

    public final AttributeType attribute;
    public final int requirement;
    public final String icon;
    public final String displayName;
    private final DoubleFunction<String> description;

    UniqueSkill(AttributeType attribute, int requirement, String icon, String displayName, DoubleFunction<String> description) {
        this.attribute = attribute;
        this.requirement = requirement;
        this.icon = icon;
        this.displayName = displayName;
        this.description = description;
    }

    /** Força da habilidade: o valor efetivo do atributo (com soft cap). */
    public static double power(int attributeLevel) {
        return Attributes.effective(attributeLevel);
    }

    /** Nível mostrado ("Lv N"): quanto o atributo passou do requisito, começando em 1. */
    public int skillLevel(int attributeLevel) {
        return attributeLevel < requirement ? 0 : attributeLevel - requirement + 1;
    }

    public String describe(int attributeLevel) {
        return description.apply(power(Math.max(attributeLevel, requirement)));
    }

    public long bit() {
        return 1L << ordinal();
    }

    public static List<UniqueSkill> of(AttributeType type) {
        List<UniqueSkill> list = new ArrayList<>();
        for (UniqueSkill s : values()) if (s.attribute == type) list.add(s);
        return list;
    }

    public static UniqueSkill byName(String s) {
        for (UniqueSkill u : values()) if (u.name().equalsIgnoreCase(s)) return u;
        return null;
    }

    // ---------------------------------------------------------------- números (e = atributo efetivo)

    static double clamp(double v, double max) {
        return Math.min(max, v);
    }

    public static double cooldown(double base, double min, double e) {
        return Math.max(min, base - e * 1.5);
    }

    public static double regenSeconds(double e) { return clamp(4 + e * 0.1, 12); }
    public static int lionHearts(double e) { return (int) clamp(2 + Math.floor(e / 10), 10); }
    public static double ironStomach(double e) { return clamp(0.2 + e * 0.01, 1.0); }
    public static double diamondSkin(double e) { return clamp(0.05 + e * 0.0025, 0.30); }
    public static double soulChance(double e) { return clamp(0.15 + e * 0.003, 0.40); }
    public static double soulBonus(double e) { return clamp(0.5 + e * 0.01, 1.5); }
    public static double execution(double e) { return clamp(0.3 + e * 0.01, 1.0); }
    public static double berserk(double e) { return clamp(0.2 + e * 0.008, 0.8); }
    public static double headshot(double e) { return clamp(0.5 + e * 0.01, 1.5); }
    public static double eagleMax(double e) { return clamp(0.4 + e * 0.01, 1.0); }
    public static double counter(double e) { return clamp(0.4 + e * 0.01, 1.2); }
    public static double sharpMind(double e) { return clamp(0.1 + e * 0.005, 0.75); }
    public static double scholar(double e) { return clamp(0.1 + e * 0.004, 0.5); }
    public static double luckyDrop(double e) { return clamp(0.1 + e * 0.004, 0.5); }
    public static double colLoot(double e) { return clamp(0.05 + e * 0.002, 0.3); }
    public static double bargain(double e) { return clamp(0.05 + e * 0.002, 0.2); }
    public static double seller(double e) { return clamp(0.05 + e * 0.002, 0.2); }
    public static double obsidian(double e) { return clamp(3 + e * 0.05, 8); }
    public static double treasure(double e) { return clamp(0.08 + e * 0.003, 0.35); }
    public static double deepBreath(double e) { return clamp(1.5 + e * 0.02, 3.0); }
    public static double archerSpeed(double e) { return clamp(3 + e * 0.05, 8); }
    public static double attackReach(double e) { return clamp(0.5 + e * 0.03, 2.0); }
    public static double potionTime(double e) { return clamp(0.25 + e * 0.01, 1.0); }
    public static double blockReach(double e) { return clamp(1 + e * 0.04, 3.0); }
    public static double craftRefund(double e) { return clamp(0.125 + e * 0.002, 0.25); }

    static String pct(double v) {
        double p = v * 100;
        return (Math.abs(p - Math.rint(p)) < 0.05 ? String.valueOf((long) Math.rint(p)) : String.format(Locale.ROOT, "%.1f", p).replace('.', ',')) + "%";
    }

    static String num(double v) {
        return Math.abs(v - Math.rint(v)) < 0.05 ? String.valueOf((long) Math.rint(v)) : String.format(Locale.ROOT, "%.1f", v).replace('.', ',');
    }

    static String secs(double v, double max) {
        return num(max > 0 ? Math.min(v, max) : v) + " s";
    }
}
