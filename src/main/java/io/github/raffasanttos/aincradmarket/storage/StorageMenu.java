package io.github.raffasanttos.aincradmarket.storage;

import io.github.raffasanttos.aincradmarket.registry.ModRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Menu do Cristal de Armazém. Só tem os slots do inventário do jogador (o armazém é virtual, desenhado pela tela),
 * então pegar e soltar itens com o mouse, arrastar e as teclas numéricas funcionam como em qualquer baú.
 * Shift + clique num slot manda aquela pilha para a pasta aberta.
 */
public class StorageMenu extends AbstractContainerMenu {
    public static final int WIDTH = 344, HEIGHT = 256;
    /** Canto da grade do inventário do jogador, relativo à tela. */
    public static final int INV_X = 108 + (12 * 18 - 9 * 18) / 2 + 1, INV_Y = HEIGHT - 4 * 18 - 4 - 5 + 1;

    /** Pasta aberta (só no servidor). {@link StorageAccess#ALL} = todas. */
    public int folder;
    /** Itens da última lista enviada ao cliente, na mesma ordem (só no servidor). */
    public java.util.List<StorageAccess.Key> lastKeys = java.util.List.of();

    public StorageMenu(int id, Inventory inv, int folder) {
        super(ModRegistry.STORAGE_MENU.get(), id);
        this.folder = folder;
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 9; c++)
                addSlot(new Slot(inv, 9 + r * 9 + c, INV_X + c * 18, INV_Y + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, INV_X + c * 18, INV_Y + 3 * 18 + 4));
    }

    public static StorageMenu client(int id, Inventory inv, FriendlyByteBuf buf) {
        return new StorageMenu(id, inv, StorageAccess.ALL);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!(player instanceof ServerPlayer sp) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack rest = StorageService.store(sp, folder, stack.copy(), true);
        if (rest.getCount() != stack.getCount()) {
            slot.set(rest);
            slot.setChanged();
            StorageService.send(sp);
        }
        return ItemStack.EMPTY; // uma pilha por clique
    }

    @Override
    public boolean stillValid(Player player) {
        return !(player instanceof ServerPlayer sp) || StorageService.hasCrystal(sp);
    }
}
