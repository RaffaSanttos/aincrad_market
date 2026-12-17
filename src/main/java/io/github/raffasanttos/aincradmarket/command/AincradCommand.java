package io.github.raffasanttos.aincradmarket.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.raffasanttos.aincradmarket.progression.AttributeType;
import io.github.raffasanttos.aincradmarket.progression.Attributes;
import io.github.raffasanttos.aincradmarket.progression.Leveling;
import io.github.raffasanttos.aincradmarket.progression.ProgressionData;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.ToLongFunction;

/**
 * /aincrad level [jogador]                          LV, XP e pontos (qualquer um vê o próprio)
 * /aincrad level set|add &lt;jogador&gt; &lt;n&gt;            muda o LV; os pontos acompanham (op)
 * /aincrad xp add &lt;jogador&gt; &lt;n&gt;                    dá XP de LV, sobe níveis normalmente (op)
 * /aincrad points attribute|skill get|set|add ...   pontos livres (op)
 * /aincrad attribute set &lt;jogador&gt; &lt;ATR&gt; &lt;n&gt;      nível de um atributo, sem mexer nos pontos (op)
 * /aincrad reset &lt;jogador&gt; attributes|skills|all       respec: zera e devolve os pontos (op)
 * /aincrad wipe &lt;jogador&gt;                            zera tudo, inclusive o LV (op)
 * /aincrad migrate &lt;jogador&gt;                         refaz a importação do LV a partir do XP vanilla (op)
 */
public final class AincradCommand {
    private static final NumberFormat FMT = NumberFormat.getIntegerInstance(new Locale("pt", "BR"));

    private AincradCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("aincrad");

        root.then(Commands.literal("level")
                .executes(c -> show(c, c.getSource().getPlayerOrException()))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(c -> show(c, EntityArgument.getPlayer(c, "player"))))
                .then(Commands.literal("set").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("level", IntegerArgumentType.integer(1))
                                        .executes(c -> {
                                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                                            Leveling.setLevel(p, IntegerArgumentType.getInteger(c, "level"));
                                            return show(c, p);
                                        }))))
                .then(Commands.literal("add").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("levels", IntegerArgumentType.integer())
                                        .executes(c -> {
                                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                                            Leveling.addLevels(p, IntegerArgumentType.getInteger(c, "levels"));
                                            return show(c, p);
                                        })))));

        root.then(Commands.literal("xp").requires(s -> s.hasPermission(2))
                .then(Commands.literal("add")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("amount", LongArgumentType.longArg(1))
                                        .executes(c -> {
                                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                                            Leveling.addXp(p, LongArgumentType.getLong(c, "amount"));
                                            return show(c, p);
                                        })))));

        root.then(Commands.literal("points").requires(s -> s.hasPermission(2))
                .then(points("attribute", e -> e.attributePoints, Leveling::setAttributePoints))
                .then(points("skill", e -> e.skillPoints, Leveling::setSkillPoints)));

        root.then(Commands.literal("attribute").requires(s -> s.hasPermission(2))
                .then(Commands.literal("set")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("attribute", StringArgumentType.word())
                                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                                java.util.Arrays.stream(AttributeType.values()).map(Enum::name), b))
                                        .then(Commands.argument("level", IntegerArgumentType.integer(0))
                                                .executes(c -> {
                                                    ServerPlayer p = EntityArgument.getPlayer(c, "player");
                                                    AttributeType t = AttributeType.byName(StringArgumentType.getString(c, "attribute"));
                                                    if (t == null) {
                                                        c.getSource().sendFailure(Component.literal("Atributo desconhecido. Use: VIG END VIT FOR DES INT SOR OFI"));
                                                        return 0;
                                                    }
                                                    Attributes.set(p, t, IntegerArgumentType.getInteger(c, "level"));
                                                    return show(c, p);
                                                }))))));

        root.then(Commands.literal("reset").requires(s -> s.hasPermission(2))
                .then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.literal("attributes").executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                            long back = Attributes.reset(p);
                            c.getSource().sendSuccess(() -> Component.literal(back + " pontos de atributo devolvidos."), true);
                            return show(c, p);
                        }))
                        .then(Commands.literal("skills").executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                            io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.reset(p);
                            c.getSource().sendSuccess(() -> Component.literal("Árvores de habilidade zeradas: pontos devolvidos."), true);
                            return show(c, p);
                        }))
                        .then(Commands.literal("all").executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                            long back = Attributes.reset(p);
                            io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.reset(p);
                            c.getSource().sendSuccess(() -> Component.literal(back + " pontos de atributo devolvidos e árvores de habilidade zeradas."), true);
                            return show(c, p);
                        }))));

        root.then(Commands.literal("wipe").requires(s -> s.hasPermission(2))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                            io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.reset(p);
                            Leveling.wipe(p);
                            return show(c, p);
                        })));

        root.then(Commands.literal("migrate").requires(s -> s.hasPermission(2))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                            Leveling.migrate(p);
                            return show(c, p);
                        })));

        d.register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> points(String name, ToLongFunction<ProgressionData.Entry> getter,
                                                                    BiConsumer<ServerPlayer, Long> setter) {
        return Commands.literal(name)
                .then(Commands.literal("get")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> show(c, EntityArgument.getPlayer(c, "player")))))
                .then(Commands.literal("set")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("amount", LongArgumentType.longArg(0))
                                        .executes(c -> {
                                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                                            setter.accept(p, LongArgumentType.getLong(c, "amount"));
                                            return show(c, p);
                                        }))))
                .then(Commands.literal("add")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("amount", LongArgumentType.longArg())
                                        .executes(c -> {
                                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                                            long cur = getter.applyAsLong(Leveling.entry(p));
                                            long add = LongArgumentType.getLong(c, "amount");
                                            long next = add > 0 && cur > Long.MAX_VALUE - add ? Long.MAX_VALUE : cur + add;
                                            setter.accept(p, Math.max(0, next));
                                            return show(c, p);
                                        }))));
    }

    private static int show(CommandContext<CommandSourceStack> c, ServerPlayer p) throws CommandSyntaxException {
        if (!Leveling.enabled()) {
            c.getSource().sendFailure(Component.literal("O LV próprio está desligado no config (progression.enabled)."));
            return 0;
        }
        ProgressionData.Entry e = Leveling.entry(p);
        Component msg = Component.literal(p.getGameProfile().getName() + ": ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal("LV " + FMT.format(e.level)).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                .append(Component.literal("  XP " + FMT.format(e.xp) + "/" + FMT.format(Leveling.xpForNext(e.level))).withStyle(ChatFormatting.YELLOW))
                .append(Component.literal("  Atributo: " + FMT.format(e.attributePoints)
                        + "  Habilidade: " + FMT.format(e.skillPoints)
                        + "  First Clears: " + e.firstClears.size()).withStyle(ChatFormatting.WHITE));
        StringBuilder attrs = new StringBuilder();
        for (AttributeType t : AttributeType.values()) attrs.append(t.name()).append(' ').append(e.attributes[t.ordinal()]).append("  ");
        Component line2 = Component.literal(attrs.toString().trim()).withStyle(ChatFormatting.AQUA);
        c.getSource().sendSuccess(() -> msg, false);
        c.getSource().sendSuccess(() -> line2, false);
        return e.level;
    }
}
