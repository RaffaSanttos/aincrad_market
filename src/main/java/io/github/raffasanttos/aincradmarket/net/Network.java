package io.github.raffasanttos.aincradmarket.net;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.block.MarketCounterBlockEntity;
import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.economy.MarketService;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Rede do mercado. O cliente só pede; o servidor confere tudo (distância, atendente, nível, saldo). */
public final class Network {
    private static final String VERSION = "8";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(AincradMarket.MOD_ID, "main"), () -> VERSION, VERSION::equals, VERSION::equals);

    private Network() {}

    public static void register() {
        int id = 0;
        CHANNEL.messageBuilder(SyncValues.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncValues::encode).decoder(SyncValues::decode).consumerMainThread(SyncValues::handle).add();
        CHANNEL.messageBuilder(Balance.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Balance::encode).decoder(Balance::decode).consumerMainThread(Balance::handle).add();
        CHANNEL.messageBuilder(OpenMarket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(OpenMarket::encode).decoder(OpenMarket::decode).consumerMainThread(OpenMarket::handle).add();
        CHANNEL.messageBuilder(Feedback.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Feedback::encode).decoder(Feedback::decode).consumerMainThread(Feedback::handle).add();
        CHANNEL.messageBuilder(Trade.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Trade::encode).decoder(Trade::decode).consumerMainThread(Trade::handle).add();
        CHANNEL.messageBuilder(MerchantOffers.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(MerchantOffers::encode).decoder(MerchantOffers::decode).consumerMainThread(MerchantOffers::handle).add();
        CHANNEL.messageBuilder(MerchantBuy.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(MerchantBuy::encode).decoder(MerchantBuy::decode).consumerMainThread(MerchantBuy::handle).add();
        CHANNEL.messageBuilder(StorageView.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StorageView::encode).decoder(StorageView::decode).consumerMainThread(StorageView::handle).add();
        CHANNEL.messageBuilder(StorageAction.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(StorageAction::encode).decoder(StorageAction::decode).consumerMainThread(StorageAction::handle).add();
        CHANNEL.messageBuilder(LoadoutChange.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(LoadoutChange::encode).decoder(LoadoutChange::decode).consumerMainThread(LoadoutChange::handle).add();
    }

    public static void syncTo(ServerPlayer player) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SyncValues(Values.table()));
    }

    public static void syncAll() {
        CHANNEL.send(PacketDistributor.ALL.noArg(), new SyncValues(Values.table()));
    }

    public static void sendBalance(ServerPlayer player, long col) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Balance(col));
    }

    public static void openMarket(ServerPlayer player, BlockPos pos, String clerk, boolean repair) {
        Col.sync(player);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new OpenMarket(pos, clerk, repair));
    }

    public static void sendMerchant(ServerPlayer player, int entityId, java.util.List<io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.Offer> offers, boolean refresh) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new MerchantOffers(entityId, offers, refresh));
    }

    public static void sendStorage(ServerPlayer player, java.util.List<io.github.raffasanttos.aincradmarket.storage.StorageAccess.Entry> entries,
                                   java.util.List<io.github.raffasanttos.aincradmarket.storage.StorageService.FolderInfo> folders, int view, int target) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StorageView(entries, folders, view, target));
    }

    public static void feedback(ServerPlayer player, boolean ok, String message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Feedback(ok, message));
    }

    private static boolean isLocalServer() {
        return net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer() != null;
    }

    // ---------------------------------------------------------------- servidor -> cliente

    /** Tabela de valores: id numérico do item (igual nos dois lados) + valor. */
    public record SyncValues(Map<Item, Long> values) {
        static void encode(SyncValues msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.values.size());
            for (Map.Entry<Item, Long> e : msg.values.entrySet()) {
                buf.writeVarInt(BuiltInRegistries.ITEM.getId(e.getKey()));
                buf.writeVarLong(e.getValue());
            }
        }

        static SyncValues decode(FriendlyByteBuf buf) {
            int n = buf.readVarInt();
            Map<Item, Long> map = new HashMap<>(n * 2);
            for (int i = 0; i < n; i++) {
                Item item = BuiltInRegistries.ITEM.byId(buf.readVarInt());
                map.put(item, buf.readVarLong());
            }
            return new SyncValues(map);
        }

        static void handle(SyncValues msg, Supplier<NetworkEvent.Context> ctx) {
            // No singleplayer o cliente e o servidor dividem a mesma tabela: não sobrescrever.
            if (!isLocalServer()) Values.replace(msg.values);
        }
    }

    public record Balance(long col) {
        static void encode(Balance msg, FriendlyByteBuf buf) { buf.writeVarLong(msg.col); }
        static Balance decode(FriendlyByteBuf buf) { return new Balance(buf.readVarLong()); }
        static void handle(Balance msg, Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.raffasanttos.aincradmarket.client.ClientMarket.setBalance(msg.col));
        }
    }

    public record OpenMarket(BlockPos pos, String clerk, boolean repair) {
        static void encode(OpenMarket msg, FriendlyByteBuf buf) { buf.writeBlockPos(msg.pos); buf.writeUtf(msg.clerk, 256); buf.writeBoolean(msg.repair); }
        static OpenMarket decode(FriendlyByteBuf buf) { return new OpenMarket(buf.readBlockPos(), buf.readUtf(256), buf.readBoolean()); }
        static void handle(OpenMarket msg, Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.raffasanttos.aincradmarket.client.ClientMarket.open(msg.pos, msg.clerk, msg.repair));
        }
    }

    public record Feedback(boolean ok, String message) {
        static void encode(Feedback msg, FriendlyByteBuf buf) { buf.writeBoolean(msg.ok); buf.writeUtf(msg.message, 512); }
        static Feedback decode(FriendlyByteBuf buf) { return new Feedback(buf.readBoolean(), buf.readUtf(512)); }
        static void handle(Feedback msg, Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.raffasanttos.aincradmarket.client.ClientMarket.feedback(msg.ok, msg.message));
        }
    }

    // ---------------------------------------------------------------- cliente -> servidor

    /** Pedido de compra ou venda num balcão. */
    public record Trade(Kind kind, BlockPos pos, int item, int slot, int count) {
        public enum Kind { BUY, SELL, SELL_ALL, REPAIR, REPAIR_ALL }

        public static Trade buy(BlockPos pos, Item item, int count) {
            return new Trade(Kind.BUY, pos, BuiltInRegistries.ITEM.getId(item), -1, count);
        }

        public static Trade sell(BlockPos pos, Item item, int slot, int count) {
            return new Trade(Kind.SELL, pos, BuiltInRegistries.ITEM.getId(item), slot, count);
        }

        public static Trade sellAll(BlockPos pos, Item item, int slot) {
            return new Trade(Kind.SELL_ALL, pos, BuiltInRegistries.ITEM.getId(item), slot, 0);
        }

        public static Trade repair(BlockPos pos, Item item, int slot) {
            return new Trade(Kind.REPAIR, pos, BuiltInRegistries.ITEM.getId(item), slot, 0);
        }

        public static Trade repairAll(BlockPos pos) {
            return new Trade(Kind.REPAIR_ALL, pos, 0, -1, 0);
        }

        static void encode(Trade msg, FriendlyByteBuf buf) {
            buf.writeEnum(msg.kind);
            buf.writeBlockPos(msg.pos);
            buf.writeVarInt(msg.item);
            buf.writeVarInt(msg.slot);
            buf.writeVarInt(msg.count);
        }

        static Trade decode(FriendlyByteBuf buf) {
            return new Trade(buf.readEnum(Kind.class), buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        }

        static void handle(Trade msg, Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            if (p == null) return;
            if (!p.level().isLoaded(msg.pos) || !(p.level().getBlockEntity(msg.pos) instanceof MarketCounterBlockEntity counter)) {
                reply(p, false, "O balcão não existe mais.");
                return;
            }
            String problem = counter.problem(p);
            if (problem != null) {
                reply(p, false, problem);
                return;
            }
            Item item = BuiltInRegistries.ITEM.byId(msg.item);
            if ((msg.kind == Kind.REPAIR || msg.kind == Kind.REPAIR_ALL) && !counter.canRepair()) {
                reply(p, false, "Este atendente não sabe consertar. Contrate um armeiro, ferreiro ou ferramenteiro.");
                return;
            }
            MarketService.Result r = switch (msg.kind) {
                case BUY -> MarketService.buy(p, item, msg.count);
                case SELL -> MarketService.sell(p, msg.slot, msg.count, item);
                case SELL_ALL -> MarketService.sellAll(p, msg.slot, item);
                case REPAIR -> MarketService.repair(p, msg.slot, item);
                case REPAIR_ALL -> MarketService.repairAll(p);
            };
            reply(p, r.ok(), r.message());
            Entity clerk = counter.findClerk();
            if (clerk != null) clerk.playSound(r.ok() ? SoundEvents.VILLAGER_YES : SoundEvents.VILLAGER_NO, 0.8F, 1.0F);
        }

        private static void reply(ServerPlayer p, boolean ok, String msg) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Feedback(ok, msg));
        }
    }

    // ---------------------------------------------------------------- mercador ambulante

    public record MerchantOffers(int entityId, java.util.List<io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.Offer> offers, boolean refresh) {
        static void encode(MerchantOffers msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeBoolean(msg.refresh);
            buf.writeVarInt(msg.offers.size());
            for (var o : msg.offers) {
                buf.writeVarInt(BuiltInRegistries.ITEM.getId(o.item()));
                buf.writeVarLong(o.price());
                buf.writeVarLong(o.normal());
                buf.writeVarInt(o.stock());
                buf.writeUtf(o.skill(), 256);
            }
        }

        static MerchantOffers decode(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            boolean refresh = buf.readBoolean();
            int n = buf.readVarInt();
            java.util.List<io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.Offer> list = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) {
                list.add(new io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.Offer(
                        BuiltInRegistries.ITEM.byId(buf.readVarInt()), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(), buf.readUtf(256)));
            }
            return new MerchantOffers(id, list, refresh);
        }

        static void handle(MerchantOffers msg, Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    io.github.raffasanttos.aincradmarket.client.ClientMarket.merchant(msg.entityId, msg.offers, msg.refresh));
        }
    }

    public record MerchantBuy(int entityId, int index) {
        static void encode(MerchantBuy msg, FriendlyByteBuf buf) { buf.writeVarInt(msg.entityId); buf.writeVarInt(msg.index); }
        static MerchantBuy decode(FriendlyByteBuf buf) { return new MerchantBuy(buf.readVarInt(), buf.readVarInt()); }

        static void handle(MerchantBuy msg, Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            if (p == null) return;
            if (!(p.level().getEntity(msg.entityId) instanceof net.minecraft.world.entity.npc.WanderingTrader trader)) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Feedback(false, "O mercador foi embora."));
                return;
            }
            MarketService.Result r = io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.buy(p, trader, msg.index);
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Feedback(r.ok(), r.message()));
            sendMerchant(p, trader.getId(), io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.load(trader), true);
        }
    }

    // ---------------------------------------------------------------- Cristal de Armazém

    public record StorageView(java.util.List<io.github.raffasanttos.aincradmarket.storage.StorageAccess.Entry> entries,
                              java.util.List<io.github.raffasanttos.aincradmarket.storage.StorageService.FolderInfo> folders, int view, int target) {
        static void encode(StorageView msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.view);
            buf.writeVarInt(msg.target);
            buf.writeVarInt(msg.folders.size());
            for (var f : msg.folders) {
                buf.writeVarInt(f.id());
                buf.writeUtf(f.name(), 64);
                buf.writeVarInt(f.blocks());
            }
            buf.writeVarInt(msg.entries.size());
            for (var e : msg.entries) {
                buf.writeItem(e.stack());
                buf.writeVarLong(e.count());
            }
        }

        static StorageView decode(FriendlyByteBuf buf) {
            int view = buf.readVarInt();
            int target = buf.readVarInt();
            int nf = buf.readVarInt();
            java.util.List<io.github.raffasanttos.aincradmarket.storage.StorageService.FolderInfo> folders = new java.util.ArrayList<>(nf);
            for (int i = 0; i < nf; i++)
                folders.add(new io.github.raffasanttos.aincradmarket.storage.StorageService.FolderInfo(buf.readVarInt(), buf.readUtf(64), buf.readVarInt()));
            int n = buf.readVarInt();
            java.util.List<io.github.raffasanttos.aincradmarket.storage.StorageAccess.Entry> list = new java.util.ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(new io.github.raffasanttos.aincradmarket.storage.StorageAccess.Entry(buf.readItem(), buf.readVarLong()));
            return new StorageView(list, folders, view, target);
        }

        static void handle(StorageView msg, Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.raffasanttos.aincradmarket.client.ClientMarket.storage(msg));
        }
    }

    /**
     * Pedido da tela do armazém. kind: 0 atualizar, 1 clique na grade (arg = botão, shift, key = item clicado),
     * 2 abrir pasta (arg), 3 nova pasta, 4 renomear (arg, text), 5 apagar pasta (arg), 6 marcar "ligar aqui" (arg).
     */
    public record StorageAction(int kind, int arg, boolean shift, net.minecraft.world.item.ItemStack key, String text, int index) {
        public static StorageAction of(int kind, int arg) { return new StorageAction(kind, arg, false, net.minecraft.world.item.ItemStack.EMPTY, "", -1); }
        /** index: posição do item na última lista recebida do servidor (-1 = nenhuma). */
        public static StorageAction grid(int button, boolean shift, net.minecraft.world.item.ItemStack key, int index) { return new StorageAction(1, button, shift, key, "", index); }
        public static StorageAction rename(int folder, String name) { return new StorageAction(4, folder, false, net.minecraft.world.item.ItemStack.EMPTY, name, -1); }

        static void encode(StorageAction msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.kind);
            buf.writeVarInt(msg.arg);
            buf.writeBoolean(msg.shift);
            buf.writeItem(msg.key);
            buf.writeUtf(msg.text, 64);
            buf.writeVarInt(msg.index + 1);
        }

        static StorageAction decode(FriendlyByteBuf buf) {
            return new StorageAction(buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readItem(), buf.readUtf(64), buf.readVarInt() - 1);
        }

        static void handle(StorageAction msg, Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            if (p == null || !(p.containerMenu instanceof io.github.raffasanttos.aincradmarket.storage.StorageMenu)) return;
            switch (msg.kind) {
                case 1 -> io.github.raffasanttos.aincradmarket.storage.StorageService.gridClick(p, msg.arg, msg.shift, msg.key, msg.index);
                case 2 -> io.github.raffasanttos.aincradmarket.storage.StorageService.select(p, msg.arg);
                case 3 -> io.github.raffasanttos.aincradmarket.storage.StorageService.create(p);
                case 4 -> io.github.raffasanttos.aincradmarket.storage.StorageService.rename(p, msg.arg, msg.text);
                case 5 -> io.github.raffasanttos.aincradmarket.storage.StorageService.delete(p, msg.arg);
                case 6 -> io.github.raffasanttos.aincradmarket.storage.StorageService.target(p, msg.arg);
                default -> io.github.raffasanttos.aincradmarket.storage.StorageService.send(p);
            }
        }
    }

    // ---------------------------------------------------------------- habilidades equipadas (Epic Fight)

    /** Equipar (skill = id) ou tirar (skill vazio) uma habilidade do Epic Fight num slot. */
    public record LoadoutChange(String slot, String skill) {
        static void encode(LoadoutChange msg, FriendlyByteBuf buf) { buf.writeUtf(msg.slot, 32); buf.writeUtf(msg.skill, 256); }
        static LoadoutChange decode(FriendlyByteBuf buf) { return new LoadoutChange(buf.readUtf(32), buf.readUtf(256)); }

        static void handle(LoadoutChange msg, Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            if (p == null || !net.minecraftforge.fml.ModList.get().isLoaded("epicfight")) return;
            String error = io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.equip(p, msg.slot, msg.skill);
            if (error != null) {
                p.displayClientMessage(net.minecraft.network.chat.Component.literal(error).withStyle(net.minecraft.ChatFormatting.RED), true);
            }
        }
    }
}
