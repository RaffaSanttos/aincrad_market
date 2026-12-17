package io.github.raffasanttos.aincradmarket.gametest;

import com.mojang.authlib.GameProfile;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.registry.ModRegistry;
import io.github.raffasanttos.aincradmarket.storage.StorageAccess;
import io.github.raffasanttos.aincradmarket.storage.StorageLinks;
import io.github.raffasanttos.aincradmarket.storage.StorageService;
import io.github.raffasanttos.aincradmarket.storage.StorageCrystalItem;
import io.github.raffasanttos.aincradmarket.storage.StorageMenu;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Cristal de Armazém: ligar em grupo, cada jogador vê só os seus links, tirar e guardar. */
@GameTestHolder(AincradMarket.MOD_ID)
@PrefixGameTestTemplate(false)
public class StorageTests {
    private static final String PLATFORM = "gametest/platform";

    private static ServerPlayer player(GameTestHelper helper, String name) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), name)) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return false; }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        Vec3 pos = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.teleportTo(level, pos.x, pos.y, pos.z, 0, 0);
        player.getInventory().clearContent();
        return player;
    }

    private static void check(GameTestHelper h, boolean ok, String msg) {
        if (!ok) h.fail(msg);
    }

    private static long count(List<StorageAccess.Entry> entries, net.minecraft.world.item.Item item) {
        return entries.stream().filter(e -> e.stack().is(item)).mapToLong(StorageAccess.Entry::count).sum();
    }

    private static long in(ServerPlayer p, int folder, net.minecraft.world.item.Item item) {
        return count(StorageAccess.contents(StorageAccess.handlers(p, folder)), item);
    }

    @GameTest(template = PLATFORM)
    public static void foldersMouseAndShift(GameTestHelper h) {
        ServerPlayer owner = player(h, "dono");
        ServerPlayer other = player(h, "outro");
        try {
            ServerLevel level = h.getLevel();
            owner.getInventory().add(new ItemStack(ModRegistry.STORAGE_CRYSTAL.get()));
            // Três barris encostados (uma "parede") e um separado.
            BlockPos a = h.absolutePos(new BlockPos(2, 1, 2)), b = a.east(), c = b.east(), far = a.west(2);
            for (BlockPos p : List.of(a, b, c, far)) level.setBlockAndUpdate(p, Blocks.BARREL.defaultBlockState());
            ((BarrelBlockEntity) level.getBlockEntity(a)).setItem(0, new ItemStack(Items.IRON_INGOT, 40));
            ((BarrelBlockEntity) level.getBlockEntity(c)).setItem(3, new ItemStack(Items.IRON_INGOT, 30));
            ((BarrelBlockEntity) level.getBlockEntity(far)).setItem(0, new ItemStack(Items.DIAMOND, 5));

            // Agachado no barril: grupo vai para uma pasta nova; o barril separado, para outra.
            StorageCrystalItem.link(owner, level, a);
            StorageCrystalItem.link(owner, level, far);
            StorageLinks.Dim dim = StorageLinks.get(level.getServer()).of(owner.getUUID(), level.dimension());
            check(h, dim.folders.size() == 2, "deveria ter 2 pastas, tem " + dim.folders.size());
            int f1 = dim.folders.get(0).id, f2 = dim.folders.get(1).id;
            check(h, dim.folders.get(0).blocks.size() == 3, "pasta 1 com " + dim.folders.get(0).blocks.size() + " blocos");
            check(h, in(owner, f1, Items.IRON_INGOT) == 70 && in(owner, f1, Items.DIAMOND) == 0, "pasta 1 errada");
            check(h, in(owner, StorageAccess.ALL, Items.DIAMOND) == 5, "Todas não somou o diamante");
            check(h, StorageAccess.handlers(other, StorageAccess.ALL).isEmpty(), "outro jogador vê os links do dono");

            StorageService.open(owner);
            StorageMenu menu = StorageService.menu(owner);
            check(h, menu != null, "menu não abriu");
            StorageService.select(owner, f1);

            // Pega no mouse, devolve 1 com o direito, devolve o resto com o esquerdo.
            StorageService.gridClick(owner, 0, false, new ItemStack(Items.IRON_INGOT), -1);
            check(h, menu.getCarried().is(Items.IRON_INGOT) && menu.getCarried().getCount() == 64, "não pegou a pilha no mouse");
            check(h, owner.getInventory().countItem(Items.IRON_INGOT) == 0, "foi direto para o inventário");
            StorageService.gridClick(owner, 1, false, ItemStack.EMPTY, -1);
            check(h, menu.getCarried().getCount() == 63, "botão direito não guardou 1");
            StorageService.gridClick(owner, 0, false, ItemStack.EMPTY, -1);
            check(h, menu.getCarried().isEmpty() && in(owner, f1, Items.IRON_INGOT) == 70, "não devolveu tudo");

            // Shift no armazém: uma pilha para o inventário.
            StorageService.gridClick(owner, 0, true, new ItemStack(Items.IRON_INGOT), -1);
            check(h, owner.getInventory().countItem(Items.IRON_INGOT) == 64, "Shift não mandou 1 pilha");

            // Item que chega do cliente com NBT diferente do baú: vale a posição na lista enviada.
            ItemStack named = new ItemStack(Items.DIAMOND, 3);
            named.setHoverName(net.minecraft.network.chat.Component.literal("Teste"));
            ((BarrelBlockEntity) level.getBlockEntity(b)).setItem(5, named);
            StorageService.send(owner);
            int idx = -1;
            for (int i = 0; i < menu.lastKeys.size(); i++) if (menu.lastKeys.get(i).tag() != null) idx = i;
            check(h, idx >= 0, "lista enviada sem o diamante com nome");
            StorageService.gridClick(owner, 0, true, new ItemStack(Items.DIAMOND), idx);
            check(h, owner.getInventory().countItem(Items.DIAMOND) == 3, "não pegou o item com NBT diferente do cliente");
            owner.getInventory().clearOrCountMatchingItems(st -> st.is(Items.DIAMOND), 64, owner.inventoryMenu.getCraftSlots());

            // Shift no inventário: vai para a pasta aberta, não para a outra.
            owner.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 10));
            menu.quickMoveStack(owner, 0);
            check(h, in(owner, f1, Items.DIAMOND) == 10 && in(owner, f2, Items.DIAMOND) == 5, "diamante foi para a pasta errada");

            // Em "Todas": item volta para onde já existe; item novo sem pasta marcada fica no inventário.
            StorageService.select(owner, StorageAccess.ALL);
            owner.getInventory().setItem(9, new ItemStack(Items.GOLD_INGOT, 7));
            menu.quickMoveStack(owner, 0);
            check(h, owner.getInventory().getItem(9).getCount() == 7, "item novo foi guardado sem pasta escolhida");
            StorageService.target(owner, f2);
            menu.quickMoveStack(owner, 0);
            check(h, in(owner, f2, Items.GOLD_INGOT) == 7, "item novo não foi para a pasta marcada");

            // Agachado num bloco ligado: desliga o grupo; pasta vazia some.
            StorageService.target(owner, f2); // desmarca
            StorageCrystalItem.link(owner, level, b);
            check(h, dim.folder(f1) == null, "pasta vazia ficou");
            check(h, dim.folders.size() == 1, "sobrou " + dim.folders.size() + " pastas");

            // Bloco quebrado sai da pasta sozinho.
            level.setBlockAndUpdate(far, Blocks.AIR.defaultBlockState());
            StorageAccess.handlers(owner, StorageAccess.ALL);
            check(h, dim.folder(f2).blocks.isEmpty(), "link de bloco quebrado ficou");
            h.succeed();
        } finally {
            owner.getServer().getPlayerList().remove(owner);
            other.getServer().getPlayerList().remove(other);
        }
    }
}
