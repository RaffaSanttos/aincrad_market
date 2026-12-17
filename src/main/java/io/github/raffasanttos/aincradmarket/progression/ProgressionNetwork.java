package io.github.raffasanttos.aincradmarket.progression;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.client.ClientProgression;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/** Canal próprio do LV, separado do canal do mercado. */
public final class ProgressionNetwork {
    private static final String VERSION = "7";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(AincradMarket.MOD_ID, "progression"), () -> VERSION, VERSION::equals, VERSION::equals);

    private ProgressionNetwork() {}

    public static void register() {
        int id = 0;
        CHANNEL.messageBuilder(Sync.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Sync::encode).decoder(Sync::decode).consumerMainThread(Sync::handle).add();
        CHANNEL.messageBuilder(SpendAttribute.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SpendAttribute::encode).decoder(SpendAttribute::decode).consumerMainThread(SpendAttribute::handle).add();
        CHANNEL.messageBuilder(ToggleUnique.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> { b.writeVarInt(m.skill()); b.writeBoolean(m.on()); })
                .decoder(b -> new ToggleUnique(b.readVarInt(), b.readBoolean())).consumerMainThread(ToggleUnique::handle).add();
        CHANNEL.messageBuilder(TreeDefsMsg.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TreeDefsMsg::encode).decoder(TreeDefsMsg::decode).consumerMainThread(TreeDefsMsg::handle).add();
        CHANNEL.messageBuilder(TreeSync.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TreeSync::encode).decoder(TreeSync::decode).consumerMainThread(TreeSync::handle).add();
        CHANNEL.messageBuilder(UnlockNode.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> { b.writeUtf(m.tree(), 64); b.writeUtf(m.node(), 64); })
                .decoder(b -> new UnlockNode(b.readUtf(64), b.readUtf(64))).consumerMainThread(UnlockNode::handle).add();
        CHANNEL.messageBuilder(OpenEnderChest.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {}).decoder(b -> new OpenEnderChest()).consumerMainThread(OpenEnderChest::handle).add();
        CHANNEL.messageBuilder(XpGain.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> { b.writeUtf(m.label(), 64); b.writeVarLong(m.amount()); b.writeBoolean(m.lv());
                    b.writeVarLong(m.into()); b.writeVarLong(m.next()); })
                .decoder(b -> new XpGain(b.readUtf(64), b.readVarLong(), b.readBoolean(), b.readVarLong(), b.readVarLong()))
                .consumerMainThread(XpGain::handle).add();
    }

    /**
     * XP ganho agora (LV ou árvore), para o aviso no canto esquerdo da tela.
     * into/next: XP dentro do nível atual e o total do nível, já depois do ganho (a barra do aviso).
     */
    public record XpGain(String label, long amount, boolean lv, long into, long next) {
        public static void send(ServerPlayer p, String label, long amount, boolean lv, long into, long next) {
            if (amount > 0 && p.connection != null) ProgressionNetwork.send(p, new XpGain(label, amount, lv, into, next));
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> io.github.raffasanttos.aincradmarket.client.XpPopups.add(label, amount, lv, into, next));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Bolso do Ender: a tecla pede, o servidor confere a habilidade e abre. */
    public record OpenEnderChest() {
        public static void request() {
            CHANNEL.sendToServer(new OpenEnderChest());
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            if (p != null) io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects.openEnderChest(p);
            ctx.get().setPacketHandled(true);
        }
    }

    public static void send(ServerPlayer player, Object msg) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg);
    }

    /** Estado do LV do jogador. */
    public record Sync(boolean enabled, int level, long xp, long xpNext, long attributePoints, long skillPoints, int[] attributes,
                       long disabledUnique) {
        void encode(FriendlyByteBuf buf) {
            buf.writeBoolean(enabled);
            buf.writeVarInt(level);
            buf.writeVarLong(xp);
            buf.writeVarLong(xpNext);
            buf.writeVarLong(attributePoints);
            buf.writeVarLong(skillPoints);
            buf.writeVarIntArray(attributes);
            buf.writeLong(disabledUnique);
        }

        static Sync decode(FriendlyByteBuf buf) {
            return new Sync(buf.readBoolean(), buf.readVarInt(), buf.readVarLong(), buf.readVarLong(),
                    buf.readVarLong(), buf.readVarLong(), buf.readVarIntArray(64), buf.readLong());
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientProgression.update(this));
        }
    }

    /** Cliente pede para gastar pontos num atributo. O servidor confere os pontos livres. */
    public record SpendAttribute(int attribute, int amount) {
        public static void request(AttributeType type, int amount) {
            CHANNEL.sendToServer(new SpendAttribute(type.ordinal(), amount));
        }

        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(attribute);
            buf.writeVarInt(amount);
        }

        static SpendAttribute decode(FriendlyByteBuf buf) {
            return new SpendAttribute(buf.readVarInt(), buf.readVarInt());
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            AttributeType[] all = AttributeType.values();
            if (p == null || attribute < 0 || attribute >= all.length || amount <= 0) return;
            Attributes.spend(p, all[attribute], Math.min(amount, 1000));
        }
    }

    /** Liga ou desliga uma habilidade única (índice de UniqueSkill). */
    public record ToggleUnique(int skill, boolean on) {
        public static void request(io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill s, boolean on) {
            CHANNEL.sendToServer(new ToggleUnique(s.ordinal(), on));
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            var all = io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill.values();
            if (p != null && skill >= 0 && skill < all.length) io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects.setEnabled(p, all[skill], on);
            ctx.get().setPacketHandled(true);
        }
    }

    // ---------------------------------------------------------------- árvores de habilidade

    private static final int MAX_JSON = 1 << 20;

    /** Definições das árvores (o JSON do datapack, árvore → texto). */
    public record TreeDefsMsg(java.util.Map<String, String> raw) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(raw.size());
            raw.forEach((k, v) -> {
                buf.writeUtf(k, 64);
                buf.writeUtf(v, MAX_JSON);
            });
        }

        static TreeDefsMsg decode(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 256);
            java.util.Map<String, String> raw = new java.util.TreeMap<>();
            for (int i = 0; i < n; i++) raw.put(buf.readUtf(64), buf.readUtf(MAX_JSON));
            return new TreeDefsMsg(raw);
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.raffasanttos.aincradmarket.client.ClientTrees.defs(raw));
        }
    }

    /** Progresso numa árvore, como o cliente precisa para desenhar. */
    public record TreeState(String id, boolean available, int level, long xp, long xpNext, long free, java.util.List<String> unlocked) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(id, 64);
            buf.writeBoolean(available);
            buf.writeVarInt(level);
            buf.writeVarLong(xp);
            buf.writeVarLong(xpNext);
            buf.writeVarLong(free);
            buf.writeVarInt(unlocked.size());
            for (String n : unlocked) buf.writeUtf(n, 64);
        }

        static TreeState decode(FriendlyByteBuf buf) {
            String id = buf.readUtf(64);
            boolean available = buf.readBoolean();
            int level = buf.readVarInt();
            long xp = buf.readVarLong(), next = buf.readVarLong(), free = buf.readVarLong();
            int n = Math.min(buf.readVarInt(), 4096);
            java.util.List<String> nodes = new java.util.ArrayList<>(n);
            for (int i = 0; i < n; i++) nodes.add(buf.readUtf(64));
            return new TreeState(id, available, level, xp, next, free, nodes);
        }
    }

    /** Estado de todas as árvores do jogador. */
    public record TreeSync(long generalFree, int transcendenceLevel, java.util.List<TreeState> trees) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarLong(generalFree);
            buf.writeVarInt(transcendenceLevel);
            buf.writeVarInt(trees.size());
            for (TreeState t : trees) t.encode(buf);
        }

        static TreeSync decode(FriendlyByteBuf buf) {
            long general = buf.readVarLong();
            int trans = buf.readVarInt();
            int n = Math.min(buf.readVarInt(), 256);
            java.util.List<TreeState> list = new java.util.ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(TreeState.decode(buf));
            return new TreeSync(general, trans, list);
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.raffasanttos.aincradmarket.client.ClientTrees.update(this));
        }
    }

    /** Cliente pede para comprar um nó. O servidor confere tudo e responde com o estado novo. */
    public record UnlockNode(String tree, String node) {
        public static void request(String tree, String node) {
            CHANNEL.sendToServer(new UnlockNode(tree, node));
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            if (p == null) return;
            var result = io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.unlock(p, tree, node);
            if (result == io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.Result.OK) {
                p.level().playSound(null, p.getX(), p.getY(), p.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP,
                        net.minecraft.sounds.SoundSource.PLAYERS, 0.4F, 1.8F);
            } else {
                io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.sync(p);
            }
        }
    }
}
