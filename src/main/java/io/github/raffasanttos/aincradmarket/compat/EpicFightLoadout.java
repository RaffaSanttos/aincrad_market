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

    /** Descrição detalhada: a nossa (aincradmarket.efskill.<id>) ou, se não houver, a do livro do Epic Fight. */
    public static String description(Skill s) {
        if (s == null) return "";
        Object[] args;
        try {
            args = s.getTooltipArgsOfScreen(new ArrayList<>()).toArray();
        } catch (Throwable t) {
            args = new Object[0];
        }
        String ours = "aincradmarket.efskill." + id(s).replace(':', '.');
        String key = net.minecraft.locale.Language.getInstance().has(ours) ? ours : s.getTranslationKey() + ".tooltip";
        return Component.translatable(key, args).getString();
    }

    /** Números do livro: custo (stamina, recarga, vida ou carga), duração e bônus de atributo. */
    public static List<String> stats(Skill s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        try {
            float c = s.getConsumption();
            String n = c == Math.floor(c) ? String.valueOf((int) c) : String.format(Locale.ROOT, "%.1f", c);
            switch (s.getResourceType()) {
                case STAMINA -> { if (c > 0) out.add("Stamina " + n); }
                case COOLDOWN -> { if (c > 0) out.add("Recarga " + n + "s"); }
                case HEALTH -> { if (c > 0) out.add("Vida " + n); }
                case WEAPON_CHARGE -> { if (c > 0) out.add("Carga " + n); }
                default -> {}
            }
            if (s.getMaxDuration() > 0) out.add("Duração " + (s.getMaxDuration() / 20) + "s");
            for (var e : s.getModfierEntry()) {
                var mod = e.getValue();
                double v = mod.getAmount();
                String amount = switch (mod.getOperation()) {
                    case ADDITION -> (v >= 0 ? "+" : "") + trim(v);
                    default -> (v >= 0 ? "+" : "") + trim(v * 100) + "%";
                };
                out.add(amount + " " + Component.translatable(e.getKey().getDescriptionId()).getString());
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String trim(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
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

    /** A habilidade existe (o mod dela está instalado)? */
    public static boolean exists(String skillId) {
        return skill(skillId) != null;
    }

    public static boolean hasLearned(Player p, String skillId) {
        Skill s = skill(skillId);
        CapabilitySkill cap = cap(p);
        return s != null && cap != null && cap.hasLearned(s);
    }

    /** Nome da habilidade no idioma de quem vê ("" se não existir). */
    public static String displayName(String skillId) {
        return name(skill(skillId));
    }

    /**
     * Ensina uma habilidade em qualquer espaço do tipo dela (aprende; equipa só se houver espaço vazio).
     * Devolve true se o jogador ainda não tinha a habilidade.
     */
    public static boolean learnAny(ServerPlayer p, String skillId) {
        Skill skill = skill(skillId);
        CapabilitySkill cap = cap(p);
        if (skill == null || cap == null || cap.hasLearned(skill)) return false;
        SkillContainer first = null;
        for (SkillContainer c : cap.getSkillContainersFor(skill.getCategory())) {
            first = c;
            break;
        }
        if (first == null) return false;
        String slotName = first.getSlot() instanceof Enum<?> e ? e.name() : first.getSlot().toString();
        return learn(p, slotName, skillId);
    }

    /** Liga os contadores das façanhas aos eventos do Epic Fight (esquivas, bloqueios e defesas perfeitas). */
    public static void watchFeats(ServerPlayer p, java.util.function.BiConsumer<ServerPlayer, String> count) {
        PlayerPatch<?> patch = EpicFightCapabilities.getEntityPatch(p, PlayerPatch.class);
        if (patch == null) return;
        var listener = patch.getEventListener();
        var dodge = java.util.UUID.fromString("6f0d5c4e-6b1a-4a43-9d0e-6a2f1c3b7a01");
        var guard = java.util.UUID.fromString("6f0d5c4e-6b1a-4a43-9d0e-6a2f1c3b7a02");
        var cast = java.util.UUID.fromString("6f0d5c4e-6b1a-4a43-9d0e-6a2f1c3b7a03");
        listener.addEventListener(yesman.epicfight.world.entity.eventlistener.PlayerEventListener.EventType.DODGE_SUCCESS_EVENT, dodge,
                ev -> count.accept(p, "dodge_success"));
        listener.addEventListener(yesman.epicfight.world.entity.eventlistener.PlayerEventListener.EventType.SKILL_CAST_EVENT, cast, ev -> {
            if (ev.isExecutable() && ev.getSkillContainer() != null && ev.getSkillContainer().getSlot() == SkillSlots.DODGE) {
                count.accept(p, "dodge");
            }
        });
        // O resultado do bloqueio só é decidido pelas outras escutas; confere no fim do tick.
        listener.addEventListener(yesman.epicfight.world.entity.eventlistener.PlayerEventListener.EventType.TAKE_DAMAGE_EVENT_ATTACK, guard, ev ->
                p.server.tell(new net.minecraft.server.TickTask(p.server.getTickCount(), () -> {
                    if (ev.isParried()) count.accept(p, "parry");
                    else if (ev.getResult() == yesman.epicfight.api.utils.AttackResult.ResultType.BLOCKED) count.accept(p, "block");
                })));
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

    /** Tudo o que a tela mostra de uma habilidade. */
    public record Info(String id, String name, ResourceLocation icon, List<String> stats, String description) {}

    public static Info info(Skill s) {
        return s == null ? null : new Info(id(s), name(s), s.getSkillTexture(), stats(s), description(s));
    }

    /** Um espaço com o que está nele (info null = vazio) e as aprendidas que cabem nele. */
    public record SlotView(String slot, String label, Info equipped, List<Info> options, List<String> elsewhere, int cooldown) {}

    public static List<SlotView> clientView(Player p) {
        List<SlotView> out = new ArrayList<>();
        CapabilitySkill cap = cap(p);
        if (cap == null) return out;
        for (String name : SLOTS) {
            SkillSlot slot = slot(name);
            SkillContainer c = slot == null ? null : cap.getSkillContainerFor(slot);
            if (c == null) continue;
            List<Info> opts = new ArrayList<>();
            List<String> other = new ArrayList<>();
            for (Skill s : learnedFor(cap, slot)) {
                opts.add(info(s));
                if (c.getSkill() != s && cap.isEquipping(s)) other.add(id(s));
            }
            out.add(new SlotView(name, label(name), info(c.getSkill()), opts, other,
                    c.onReplaceCooldown() ? c.getReplaceCooldown() / 20 + 1 : 0));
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
