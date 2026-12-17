package io.github.raffasanttos.aincradmarket.compat;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPAddLearnedSkill;
import yesman.epicfight.network.server.SPChangeSkill;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.SkillCategory;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.SkillSlot;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.skill.CapabilitySkill;
import yesman.epicfight.world.gamerule.EpicFightGameRules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Habilidades equipadas do Epic Fight. Só é carregada com o Epic Fight instalado (ver ModList antes de chamar).
 * Slots pelo nome do enum (DODGE, GUARD, MOVER, IDENTITY, PASSIVE1..3); habilidades pelo id ("epicfight:roll").
 */
public final class EpicFightLoadout {
    /** Ordem da tela. */
    public static final String[] SLOTS = {"DODGE", "GUARD", "MOVER", "IDENTITY", "PASSIVE1", "PASSIVE2", "PASSIVE3"};

    private EpicFightLoadout() {}

    // ---------------------------------------------------------------- comum

    static SkillSlot slot(String name) {
        try {
            return SkillSlots.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static Skill skill(String id) {
        if (id == null || id.isEmpty()) return null;
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return null;
        try {
            Skill s = yesman.epicfight.api.data.reloader.SkillManager.getSkill(rl.toString());
            return s;
        } catch (Throwable t) {
            return null;
        }
    }

    static String id(Skill s) {
        return s == null || s.getRegistryName() == null ? "" : s.getRegistryName().toString();
    }

    static CapabilitySkill cap(Player p) {
        PlayerPatch<?> patch = EpicFightCapabilities.getEntityPatch(p, PlayerPatch.class);
        return patch == null ? null : patch.getSkillCapability();
    }

    public static String name(Skill s) {
        return s == null ? "" : s.getDisplayName().getString();
    }

    public static String description(Skill s) {
        if (s == null) return "";
        try {
            Object[] args = s.getTooltipArgsOfScreen(new ArrayList<>()).toArray();
            return Component.translatable(s.getTranslationKey() + ".tooltip", args).getString();
        } catch (Throwable t) {
            return Component.translatable(s.getTranslationKey() + ".tooltip").getString();
        }
    }

    /** Habilidades aprendidas que cabem no slot, por nome. */
    static List<Skill> learnedFor(CapabilitySkill cap, SkillSlot slot) {
        SkillCategory cat = slot.category();
        List<Skill> list = new ArrayList<>(cap.listAcquiredSkills().filter(s -> s != null && s.getCategory() == cat).toList());
        list.sort(Comparator.comparing(EpicFightLoadout::name, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    // ---------------------------------------------------------------- servidor

    /** Equipa (ou tira, com skillId vazio). Devolve null se deu certo, ou o motivo. */
    public static String equip(ServerPlayer p, String slotName, String skillId) {
        SkillSlot slot = slot(slotName);
        CapabilitySkill cap = cap(p);
        if (slot == null || cap == null) return "Espaço inválido.";
        SkillContainer container = cap.getSkillContainerFor(slot);
        if (container == null) return "Espaço inválido.";
        Skill skill = skill(skillId);
        if (skill != null) {
            if (skill.getCategory() != slot.category()) return "Essa habilidade não cabe nesse espaço.";
            if (!cap.hasLearned(skill)) return "Você ainda não aprendeu " + name(skill) + ".";
            if (container.getSkill() == skill) return null;
        } else if (container.isEmpty()) {
            return null;
        }
        if (container.onReplaceCooldown()) {
            return "Aguarde " + (container.getReplaceCooldown() / 20 + 1) + "s para trocar de novo.";
        }
        // Passivas: a mesma habilidade não fica em dois espaços; tira do outro primeiro.
        if (skill != null) {
            for (SkillContainer other : cap.getSkillContainersFor(slot.category())) {
                if (other != container && other.getSkill() == skill) set(p, other, null);
            }
        }
        set(p, container, skill);
        int cooldown = EpicFightGameRules.SKILL_REPLACE_COOLDOWN.getRuleValue(p.level());
        if (cooldown > 0 && !p.isCreative()) {
            container.setReplaceCooldown(cooldown);
            EpicFightNetworkManager.sendToPlayer(
                    yesman.epicfight.network.server.SPSetSkillContainerValue.replaceCooldown(slot, cooldown, p.getId()), p);
        }
        return null;
    }

    private static void set(ServerPlayer p, SkillContainer container, Skill skill) {
        container.setSkill(skill);
        EpicFightNetworkManager.sendToAllPlayerTrackingThisEntityWithSelf(new SPChangeSkill(container.getSlot(), p.getId(), skill), p);
    }

    /**
     * Árvore de habilidades liberou uma habilidade: aprende e só equipa se houver espaço vazio
     * (o slot pedido, ou qualquer passiva livre). Nunca troca o que o jogador escolheu.
     */
    public static boolean learn(ServerPlayer p, String slotName, String skillId) {
        SkillSlot slot = slot(slotName);
        Skill skill = skill(skillId);
        CapabilitySkill cap = cap(p);
        if (slot == null || skill == null || cap == null) return false;
        if (!cap.hasLearned(skill)) {
            cap.addLearnedSkill(skill);
            EpicFightNetworkManager.sendToPlayer(new SPAddLearnedSkill(id(skill)), p);
        }
        if (cap.isEquipping(skill)) return true;
        SkillContainer target = cap.getSkillContainerFor(slot);
        if (target == null || !target.isEmpty()) target = cap.getFirstEmptyContainer(skill.getCategory());
        if (target != null && target.isEmpty()) set(p, target, skill);
        return true;
    }

    // ---------------------------------------------------------------- cliente

    /** Linhas da lista: {slot, rótulo, id equipado, nome equipado, descrição equipada}. */
    public static List<String[]> clientSlots(Player p) {
        List<String[]> out = new ArrayList<>();
        CapabilitySkill cap = cap(p);
        if (cap == null) return out;
        for (String name : SLOTS) {
            SkillSlot slot = slot(name);
            SkillContainer c = slot == null ? null : cap.getSkillContainerFor(slot);
            if (c == null) continue;
            Skill s = c.getSkill();
            out.add(new String[]{name, label(name), id(s), name(s), description(s)});
        }
        return out;
    }

    /** Opções do slot: {id, nome, descrição, estado} com estado "equipped", "other" (em outra passiva) ou "". */
    public static List<String[]> clientOptions(Player p, String slotName) {
        List<String[]> out = new ArrayList<>();
        SkillSlot slot = slot(slotName);
        CapabilitySkill cap = cap(p);
        if (slot == null || cap == null) return out;
        SkillContainer here = cap.getSkillContainerFor(slot);
        for (Skill s : learnedFor(cap, slot)) {
            String state = here != null && here.getSkill() == s ? "equipped" : cap.isEquipping(s) ? "other" : "";
            out.add(new String[]{id(s), name(s), description(s), state});
        }
        return out;
    }

    /** Segundos até poder trocar o slot de novo (0 = livre). */
    public static int clientCooldown(Player p, String slotName) {
        SkillSlot slot = slot(slotName);
        CapabilitySkill cap = cap(p);
        SkillContainer c = slot == null || cap == null ? null : cap.getSkillContainerFor(slot);
        return c == null || !c.onReplaceCooldown() ? 0 : c.getReplaceCooldown() / 20 + 1;
    }

    public static String label(String slot) {
        return switch (slot) {
            case "DODGE" -> "Esquiva";
            case "GUARD" -> "Bloqueio";
            case "MOVER" -> "Mobilidade";
            case "IDENTITY" -> "Identidade";
            case "PASSIVE1" -> "Passiva I";
            case "PASSIVE2" -> "Passiva II";
            case "PASSIVE3" -> "Passiva III";
            default -> slot;
        };
    }
}
