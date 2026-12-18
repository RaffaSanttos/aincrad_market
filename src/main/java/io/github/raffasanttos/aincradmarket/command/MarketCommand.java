package io.github.raffasanttos.aincradmarket.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.github.raffasanttos.aincradmarket.Config;
import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.net.Network;
import io.github.raffasanttos.aincradmarket.value.CustomValues;
import io.github.raffasanttos.aincradmarket.value.ValueEngine;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /market value [item]          valor do item (padrão: o da mão)
 * /market setvalue &lt;v&gt; [item]  define ou muda o valor (op)
 * /market removevalue [item]    tira o item do mercado (op)
 * /market resetvalue [item]     volta ao valor calculado (op)
 * /market reload                recalcula tudo (op)
 * /market missing               itens sem valor, lista em config/aincradmarket/missing.txt
 * /market import projecte       copia os valores personalizados do ProjectE (op)
 * /market balance [jogador]     saldo em Col
 * /market col give|take|set &lt;jogador&gt; &lt;valor&gt;  mexe no saldo (op)
 */
public final class MarketCommand {
    private static final NumberFormat FMT = NumberFormat.getIntegerInstance(new Locale("pt", "BR"));
    private static final SimpleCommandExceptionType EMPTY_HAND =
            new SimpleCommandExceptionType(Component.literal("Segure um item na mão ou diga qual item."));

    private MarketCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> d, CommandBuildContext ctx) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("market");

        root.then(Commands.literal("value")
                .executes(c -> value(c, hand(c)))
                .then(Commands.argument("item", ItemArgument.item(ctx))
                        .executes(c -> value(c, ItemArgument.getItem(c, "item").getItem()))));

        root.then(Commands.literal("setvalue").requires(s -> s.hasPermission(2))
                .then(Commands.argument("value", LongArgumentType.longArg(0))
                        .executes(c -> set(c, hand(c), LongArgumentType.getLong(c, "value")))
                        .then(Commands.argument("item", ItemArgument.item(ctx))
                                .executes(c -> set(c, ItemArgument.getItem(c, "item").getItem(), LongArgumentType.getLong(c, "value"))))));

        root.then(Commands.literal("removevalue").requires(s -> s.hasPermission(2))
                .executes(c -> set(c, hand(c), 0))
                .then(Commands.argument("item", ItemArgument.item(ctx))
                        .executes(c -> set(c, ItemArgument.getItem(c, "item").getItem(), 0))));

        root.then(Commands.literal("resetvalue").requires(s -> s.hasPermission(2))
                .executes(c -> reset(c, hand(c)))
                .then(Commands.argument("item", ItemArgument.item(ctx))
                        .executes(c -> reset(c, ItemArgument.getItem(c, "item").getItem()))));

        root.then(Commands.literal("reload").requires(s -> s.hasPermission(2)).executes(MarketCommand::reload));
        // Habilidades raras: onde conseguir cada uma e o progresso das façanhas.
        for (String name : new String[]{"facanhas", "raras"}) {
            root.then(Commands.literal(name).executes(c -> {
                net.minecraft.server.level.ServerPlayer p = c.getSource().getPlayerOrException();
                io.github.raffasanttos.aincradmarket.progression.rare.RareSkillEvents.describe(p, line -> c.getSource().sendSuccess(() -> line, false));
                return 1;
            }));
        }
        root.then(Commands.literal("missing").executes(MarketCommand::missing));
        root.then(Commands.literal("import").requires(s -> s.hasPermission(2))
                .then(Commands.literal("projecte").executes(MarketCommand::importProjectE)));

        root.then(Commands.literal("balance")
                .executes(c -> balance(c, c.getSource().getPlayerOrException()))
                .then(Commands.argument("player", EntityArgument.player()).requires(s -> s.hasPermission(2))
                        .executes(c -> balance(c, EntityArgument.getPlayer(c, "player")))));
        for (String op : new String[]{"give", "take", "set"}) {
            root.then(Commands.literal("col").requires(s -> s.hasPermission(2))
                    .then(Commands.literal(op)
                            .then(Commands.argument("player", EntityArgument.player())
                                    .then(Commands.argument("amount", LongArgumentType.longArg(0))
                                            .executes(c -> changeCol(c, op, EntityArgument.getPlayer(c, "player"),
                                                    LongArgumentType.getLong(c, "amount")))))));
        }

        // Moedas de Col: sacar do saldo e depositar as moedas do inventário.
        for (String name : new String[]{"sacar", "withdraw"}) {
            root.then(Commands.literal(name)
                    .then(Commands.argument("amount", LongArgumentType.longArg(1))
                            .executes(c -> coinResult(c, io.github.raffasanttos.aincradmarket.economy.ColCoins.withdraw(
                                    c.getSource().getPlayerOrException(), LongArgumentType.getLong(c, "amount"))))));
        }
        for (String name : new String[]{"depositar", "deposit"}) {
            root.then(Commands.literal(name)
                    .executes(c -> coinResult(c, io.github.raffasanttos.aincradmarket.economy.ColCoins.depositAll(
                            c.getSource().getPlayerOrException()))));
        }

        root.then(Commands.literal("convertemc").executes(c -> convertEmc(c, c.getSource().getPlayerOrException(), false))
                .then(Commands.argument("player", EntityArgument.player()).requires(s -> s.hasPermission(2))
                        .executes(c -> convertEmc(c, EntityArgument.getPlayer(c, "player"), true))));

        d.register(root);
    }

    private static int coinResult(CommandContext<CommandSourceStack> c, io.github.raffasanttos.aincradmarket.economy.MarketService.Result r) {
        if (!r.ok()) {
            c.getSource().sendFailure(Component.literal(r.message()));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal(r.message()).withStyle(ChatFormatting.GOLD), false);
        return (int) Math.min(Integer.MAX_VALUE, r.amount());
    }

    private static int balance(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        long col = Col.get(p);
        c.getSource().sendSuccess(() -> Component.literal("Saldo de " + p.getName().getString() + ": ")
                .append(Component.literal(Col.format(col)).withStyle(ChatFormatting.GOLD)), false);
        return (int) Math.min(Integer.MAX_VALUE, col);
    }

    private static int changeCol(CommandContext<CommandSourceStack> c, String op, ServerPlayer p, long amount) {
        switch (op) {
            case "give" -> Col.add(p, amount);
            case "take" -> Col.set(p, Math.max(0, Col.get(p) - amount));
            default -> Col.set(p, amount);
        }
        long col = Col.get(p);
        c.getSource().sendSuccess(() -> Component.literal("Saldo de " + p.getName().getString() + " agora: " + Col.format(col))
                .withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /** EMC guardado no ProjectE → Col. Uma vez por jogador (op pode forçar para outro jogador). */
    private static int convertEmc(CommandContext<CommandSourceStack> c, ServerPlayer p, boolean force) {
        if (!Config.EMC_CONVERSION.get()) {
            c.getSource().sendFailure(Component.literal("A conversão de EMC está desligada na config."));
            return 0;
        }
        if (!io.github.raffasanttos.aincradmarket.compat.ProjectEConversion.available()) {
            c.getSource().sendFailure(Component.literal("O ProjectE não está instalado."));
            return 0;
        }
        var data = io.github.raffasanttos.aincradmarket.economy.BalanceData.get(p.server);
        if (data.emcConverted(p.getUUID()) && !force) {
            c.getSource().sendFailure(Component.literal("Você já converteu seu EMC. Só dá para fazer isso uma vez."));
            return 0;
        }
        java.math.BigInteger emc = io.github.raffasanttos.aincradmarket.compat.ProjectEConversion.emc(p);
        if (emc == null) {
            c.getSource().sendFailure(Component.literal("Não consegui ler o EMC."));
            return 0;
        }
        java.math.BigDecimal colExact = new java.math.BigDecimal(emc).multiply(java.math.BigDecimal.valueOf(Config.EMC_RATE.get()));
        long col = colExact.compareTo(java.math.BigDecimal.valueOf(Long.MAX_VALUE / 2)) > 0
                ? Long.MAX_VALUE / 2 : colExact.longValue();
        if (!io.github.raffasanttos.aincradmarket.compat.ProjectEConversion.clear(p)) {
            c.getSource().sendFailure(Component.literal("Não consegui zerar o EMC; nada foi convertido."));
            return 0;
        }
        Col.add(p, col);
        data.markEmcConverted(p.getUUID());
        c.getSource().sendSuccess(() -> Component.literal(FMT.format(emc) + " EMC de " + p.getName().getString()
                + " viraram " + Col.format(col) + ".").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static Item hand(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ItemStack s = c.getSource().getPlayerOrException().getMainHandItem();
        if (s.isEmpty()) throw EMPTY_HAND.create();
        return s.getItem();
    }

    private static String col(long v) {
        return FMT.format(v) + " Col";
    }

    private static Component name(Item item) {
        return new ItemStack(item).getHoverName();
    }

    private static int value(CommandContext<CommandSourceStack> c, Item item) {
        long v = Values.of(item);
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        Long custom = CustomValues.get().get(id);
        if (v <= 0) {
            String why = custom != null && custom == 0 ? " (removido do mercado)" : " (sem valor: use /market setvalue)";
            c.getSource().sendSuccess(() -> Component.empty().append(name(item))
                    .append(Component.literal(why).withStyle(ChatFormatting.RED)), false);
            return 0;
        }
        String origin = custom != null ? "definido à mão" : "calculado";
        int level = Config.requiredLevel(v);
        c.getSource().sendSuccess(() -> Component.empty().append(name(item)).append(": ")
                .append(Component.literal(col(v)).withStyle(ChatFormatting.GOLD))
                .append(Component.literal(" (" + origin + ")  compra " + col(Values.buyPrice(v)) + " · venda "
                        + col(Values.sellPrice(v)) + (level > 0 ? " · nível " + level : "")).withStyle(ChatFormatting.GRAY)), false);
        return (int) Math.min(Integer.MAX_VALUE, v);
    }

    private static int set(CommandContext<CommandSourceStack> c, Item item, long v) {
        CustomValues.set(BuiltInRegistries.ITEM.getKey(item), v);
        refresh(c);
        long now = Values.of(item);
        c.getSource().sendSuccess(() -> Component.empty().append(name(item)).append(v == 0
                ? Component.literal(" removido do mercado.").withStyle(ChatFormatting.YELLOW)
                : Component.literal(" agora vale " + col(now) + ".").withStyle(ChatFormatting.GREEN)), true);
        return 1;
    }

    private static int reset(CommandContext<CommandSourceStack> c, Item item) {
        boolean had = CustomValues.reset(BuiltInRegistries.ITEM.getKey(item));
        if (!had) {
            c.getSource().sendFailure(Component.literal("Esse item não tem valor definido à mão."));
            return 0;
        }
        refresh(c);
        long now = Values.of(item);
        c.getSource().sendSuccess(() -> Component.empty().append(name(item)).append(Component.literal(
                now > 0 ? " voltou ao valor calculado: " + col(now) + "." : " voltou ao cálculo, mas ficou sem valor.")
                .withStyle(ChatFormatting.GREEN)), true);
        return 1;
    }

    private static void refresh(CommandContext<CommandSourceStack> c) {
        Values.recompute(c.getSource().getServer());
        Network.syncAll();
    }

    private static int reload(CommandContext<CommandSourceStack> c) {
        CustomValues.load();
        Values.recompute(c.getSource().getServer());
        Network.syncAll();
        ValueEngine.Result r = Values.last();
        c.getSource().sendSuccess(() -> Component.literal("Valores recalculados: " + FMT.format(r.values().size())
                + " itens com valor (" + r.millis() + " ms).").withStyle(ChatFormatting.GREEN), true);
        return r.values().size();
    }

    private static int missing(CommandContext<CommandSourceStack> c) {
        List<String> lines = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR || Values.of(item) > 0) continue;
            lines.add(BuiltInRegistries.ITEM.getKey(item).toString());
        }
        lines.sort(null);
        Path f = CustomValues.dir().resolve("missing.txt");
        try {
            Files.createDirectories(CustomValues.dir());
            List<String> out = new ArrayList<>();
            out.add("# Itens sem valor (" + lines.size() + "). Para dar valor: /market setvalue <valor> <item>");
            out.addAll(lines);
            Files.write(f, out, StandardCharsets.UTF_8);
        } catch (IOException e) {
            c.getSource().sendFailure(Component.literal("Não consegui salvar " + f));
        }
        int total = BuiltInRegistries.ITEM.size() - 1;
        c.getSource().sendSuccess(() -> Component.literal(FMT.format(lines.size()) + " de " + FMT.format(total)
                + " itens estão sem valor. Lista em config/aincradmarket/missing.txt").withStyle(ChatFormatting.YELLOW), false);
        return lines.size();
    }

    private static int importProjectE(CommandContext<CommandSourceStack> c) {
        Path f = CustomValues.projectEFile();
        if (!Files.exists(f)) {
            c.getSource().sendFailure(Component.literal("Não achei config/ProjectE/custom_emc.json."));
            return 0;
        }
        int n = CustomValues.importFrom(f, false);
        refresh(c);
        c.getSource().sendSuccess(() -> Component.literal(n + " valores novos importados do ProjectE (os que você já tinha definido aqui foram mantidos).")
                .withStyle(ChatFormatting.GREEN), true);
        return n;
    }
}
