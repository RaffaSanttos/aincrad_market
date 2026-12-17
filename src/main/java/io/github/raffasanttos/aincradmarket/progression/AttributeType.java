package io.github.raffasanttos.aincradmarket.progression;

/** Os 8 atributos no estilo Dark Souls. A ordem é a do pacote de rede e da tela: não reordenar, só acrescentar no fim. */
public enum AttributeType {
    VIG("Vigor", "Vida máxima"),
    END("Fôlego", "Stamina do Epic Fight"),
    VIT("Vitalidade", "Armadura, robustez e firmeza"),
    FOR("Força", "Dano corpo a corpo e impacto"),
    DES("Destreza", "Velocidade de ataque, crítico e arco"),
    INT("Inteligência", "Dano e resistência mágica"),
    SOR("Sorte", "Sorte, dano crítico e esquiva"),
    OFI("Ofício", "Mineração, fortuna e reparo");

    public final String displayName;
    public final String summary;

    AttributeType(String displayName, String summary) {
        this.displayName = displayName;
        this.summary = summary;
    }

    public static AttributeType byName(String s) {
        for (AttributeType t : values()) if (t.name().equalsIgnoreCase(s)) return t;
        return null;
    }
}
