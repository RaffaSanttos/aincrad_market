package io.github.raffasanttos.aincradmarket.merchant;

import io.github.raffasanttos.aincradmarket.Config;
import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.economy.MarketService;
import io.github.raffasanttos.aincradmarket.net.Network;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Mercador ambulante: o mercador do Minecraft chega com algumas ofertas raras em Col, com desconto e poucas unidades.
 * Clique abre as ofertas; agachado abre as trocas normais dele.
 */
public final class TravelingMerchant {
    public static final String TAG = "aincradmarket_offers";

    /** Uma oferta: item, preço com desconto, preço normal, quantas sobraram. */
    public record Offer(Item item, long price, long normal, int stock) {}

    private TravelingMerchant() {}

    // ---------------------------------------------------------------- chegada

    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || event.loadedFromDisk() || !Config.MERCHANT.get()) return;
        if (!(event.getEntity() instanceof WanderingTrader trader)) return;
        if (trader.getPersistentData().contains(TAG)) return;
        RandomSource rnd = trader.getRandom();
        if (rnd.nextDouble() >= Config.MERCHANT_CHANCE.get()) return;
        List<Offer> offers = generate(rnd);
        if (offers.isEmpty()) return;
        save(trader, offers);
        trader.setCustomName(Component.literal("Mercador Ambulante").withStyle(ChatFormatting.GOLD));
        if (event.getLevel() instanceof ServerLevel level) {
            for (ServerPlayer p : level.players()) {
                if (p.distanceToSqr(trader) < 96 * 96) {
                    p.displayClientMessage(Component.literal("Um mercador ambulante chegou por perto, com ofertas em Col.")
                            .withStyle(ChatFormatting.GOLD), false);
                }
            }
        }
    }

    /** Sorteia ofertas entre os itens com valor na faixa da config. */
    public static List<Offer> generate(RandomSource rnd) {
        long min = Config.MERCHANT_MIN_VALUE.get(), max = Config.MERCHANT_MAX_VALUE.get();
        List<Item> pool = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            long v = Values.of(item);
            if (v < min || v > max || item == Items.ENCHANTED_BOOK || io.github.raffasanttos.aincradmarket.economy.ColCoins.isCoin(item)) continue;
            String path = BuiltInRegistries.ITEM.getKey(item).getPath();
            if (path.contains("spawn_egg") || path.contains("command_block")) continue;
            pool.add(item);
        }
        List<Offer> offers = new ArrayList<>();
        int n = Math.min(Config.MERCHANT_OFFERS.get(), pool.size());
        double dMin = Config.MERCHANT_MIN_DISCOUNT.get(), dMax = Math.max(dMin, Config.MERCHANT_MAX_DISCOUNT.get());
        for (int i = 0; i < n; i++) {
            Item item = pool.remove(rnd.nextInt(pool.size()));
            long normal = Values.buyPrice(Values.of(item));
            double discount = dMin + rnd.nextDouble() * (dMax - dMin);
            long price = Math.max(1, Math.round(normal * (1 - discount)));
            // Não pode sair mais barato que a venda: senão comprar e revender daria lucro.
            price = Math.max(price, Values.sellPrice(Values.of(item)) + 1);
            int stock = (int) Math.max(1, Math.min(16, 32768 / Math.max(1, Values.of(item))));
            offers.add(new Offer(item, price, normal, stock));
        }
        return offers;
    }

    public static List<Offer> load(WanderingTrader trader) {
        List<Offer> list = new ArrayList<>();
        for (Tag t : trader.getPersistentData().getList(TAG, Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(c.getString("Item"))).orElse(Items.AIR);
            if (item == Items.AIR) continue;
            list.add(new Offer(item, c.getLong("Price"), c.getLong("Normal"), c.getInt("Stock")));
        }
        return list;
    }

    public static void save(WanderingTrader trader, List<Offer> offers) {
        ListTag list = new ListTag();
        for (Offer o : offers) {
            CompoundTag c = new CompoundTag();
            c.putString("Item", BuiltInRegistries.ITEM.getKey(o.item()).toString());
            c.putLong("Price", o.price());
            c.putLong("Normal", o.normal());
            c.putInt("Stock", o.stock());
            list.add(c);
        }
        trader.getPersistentData().put(TAG, list);
    }

    // ---------------------------------------------------------------- uso

    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof WanderingTrader trader) || event.getEntity().isShiftKeyDown()) return;
        // As ofertas só existem no servidor; o pacote de interação já foi mandado, o cliente não precisa cancelar.
        if (event.getLevel().isClientSide || !trader.getPersistentData().contains(TAG)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getEntity() instanceof ServerPlayer p) {
            Col.sync(p);
            Network.sendMerchant(p, trader.getId(), load(trader), false);
        }
    }

    /** Compra uma unidade da oferta. */
    public static MarketService.Result buy(ServerPlayer p, WanderingTrader trader, int index) {
        if (!trader.isAlive() || trader.distanceToSqr(p) > 8 * 8) return new MarketService.Result(false, "O mercador está longe.", 0);
        List<Offer> offers = load(trader);
        if (index < 0 || index >= offers.size()) return new MarketService.Result(false, "Essa oferta não existe mais.", 0);
        Offer o = offers.get(index);
        if (o.stock() <= 0) return new MarketService.Result(false, "Esgotado.", 0);
        if (!MarketService.meetsLevel(p, o.item())) {
            return new MarketService.Result(false, "Precisa do nível " + MarketService.requiredLevel(o.item()) + " para comprar isso.", 0);
        }
        long bal = Col.get(p);
        if (bal < o.price()) return new MarketService.Result(false, "Saldo insuficiente: falta " + Col.format(o.price() - bal) + ".", 0);
        Col.set(p, bal - o.price());
        ItemStack stack = new ItemStack(o.item());
        String name = stack.getHoverName().getString();
        if (!p.getInventory().add(stack)) p.drop(stack, false);
        p.inventoryMenu.broadcastChanges();
        offers.set(index, new Offer(o.item(), o.price(), o.normal(), o.stock() - 1));
        save(trader, offers);
        trader.playSound(SoundEvents.WANDERING_TRADER_YES, 1.0F, 1.0F);
        return new MarketService.Result(true, "Comprou " + name + " por " + Col.format(o.price()) + ".", o.price());
    }
}
