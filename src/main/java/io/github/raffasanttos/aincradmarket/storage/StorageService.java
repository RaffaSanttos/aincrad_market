package io.github.raffasanttos.aincradmarket.storage;

import io.github.raffasanttos.aincradmarket.net.Network;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static io.github.raffasanttos.aincradmarket.storage.StorageAccess.ALL;

/** O que a tela do armazém pede, feito no servidor. */
public final class StorageService {
    /** Teto de tipos de item mandados ao cliente (o pacote tem limite de tamanho). */
    public static final int MAX_ENTRIES = 12000;
    public static final int MAX_NAME = 32;

    public record FolderInfo(int id, String name, int blocks) {}

    private StorageService() {}

    public static boolean hasCrystal(ServerPlayer p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).getItem() instanceof StorageCrystalItem) return true;
        return false;
    }

    private static StorageLinks.Dim dim(ServerPlayer p) {
        return StorageLinks.get(p.server).of(p.getUUID(), p.serverLevel().dimension());
    }

    @Nullable
    public static StorageMenu menu(ServerPlayer p) {
        return p.containerMenu instanceof StorageMenu m ? m : null;
    }

    public static void open(ServerPlayer p) {
        StorageLinks.Dim d = dim(p);
        int view = d.folder(d.view) != null ? d.view : ALL;
        NetworkHooks.openScreen(p, new SimpleMenuProvider((id, inv, pl) -> new StorageMenu(id, inv, view), Component.literal("Armazém")));
        send(p);
    }

    /** Manda o conteúdo da pasta aberta e a lista de pastas. */
    public static void send(ServerPlayer p) {
        StorageMenu m = menu(p);
        if (m == null) return;
        StorageLinks.Dim d = dim(p);
        if (m.folder != ALL && d.folder(m.folder) == null) m.folder = ALL;
        List<StorageAccess.Entry> entries = StorageAccess.contents(StorageAccess.handlers(p, m.folder));
        if (entries.size() > MAX_ENTRIES) entries = entries.subList(0, MAX_ENTRIES);
        m.lastKeys = entries.stream().map(e -> StorageAccess.Key.of(e.stack())).toList();
        List<FolderInfo> folders = new ArrayList<>();
        for (StorageLinks.Folder f : d.folders) folders.add(new FolderInfo(f.id, f.name, f.blocks.size()));
        Network.sendStorage(p, entries, folders, m.folder, d.target);
    }

    /**
     * Guarda na pasta aberta, primeiro onde o mesmo item já está. Na vista "Todas", o item volta para onde ele já existe;
     * item novo vai para a pasta marcada como "Ligar aqui", se houver. Devolve o que não coube.
     */
    public static ItemStack store(ServerPlayer p, int view, ItemStack stack, boolean tell) {
        if (stack.isEmpty()) return stack;
        if (stack.getItem() instanceof StorageCrystalItem) {
            if (tell) Network.feedback(p, false, "O cristal não pode ser guardado.");
            return stack;
        }
        ItemStack rest;
        if (view != ALL) {
            rest = StorageAccess.insert(StorageAccess.handlers(p, view), stack, false);
        } else {
            rest = StorageAccess.insert(StorageAccess.handlers(p, ALL), stack, true);
            StorageLinks.Dim d = dim(p);
            if (!rest.isEmpty() && d.folder(d.target) != null)
                rest = StorageAccess.insert(StorageAccess.handlers(p, d.target), rest, false);
            if (tell && rest.getCount() == stack.getCount() && d.folder(d.target) == null) {
                Network.feedback(p, false, "Item novo: abra uma pasta para guardar.");
                return rest;
            }
        }
        if (tell && rest.getCount() == stack.getCount()) Network.feedback(p, false, "Sem espaço nesta pasta.");
        return rest;
    }

    /**
     * Clique na grade do armazém. Com item no mouse: guarda (esquerdo = tudo, direito = 1).
     * Mouse vazio: esquerdo = pega uma pilha, direito = meia pilha, Shift = manda uma pilha para o inventário.
     */
    public static void gridClick(ServerPlayer p, int button, boolean shift, ItemStack key, int index) {
        StorageMenu m = menu(p);
        if (m == null) return;
        ItemStack carried = m.getCarried();
        if (!carried.isEmpty()) {
            ItemStack part = button == 1 ? carried.copyWithCount(1) : carried.copy();
            ItemStack rest = store(p, m.folder, part, true);
            carried.shrink(part.getCount() - rest.getCount());
            m.setCarried(carried.isEmpty() ? ItemStack.EMPTY : carried);
        } else if (!key.isEmpty()) {
            List<IItemHandler> handlers = StorageAccess.handlers(p, m.folder);
            // O item que vem do cliente pode chegar com NBT diferente do baú (mods que mudam o NBT enviado
            // pela rede, como afixos do Apotheosis). Por isso vale a posição na última lista enviada.
            StorageAccess.Key k = index >= 0 && index < m.lastKeys.size() && m.lastKeys.get(index).item() == key.getItem()
                    ? m.lastKeys.get(index) : StorageAccess.Key.of(key);
            ItemStack got = StorageAccess.extract(handlers, k, key.getMaxStackSize());
            if (got.isEmpty()) {
                String why = StorageAccess.whyNotExtracted(handlers, k);
                Network.feedback(p, false, why);
                // No topo da tela a frase é cortada; no chat ela fica inteira.
                p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Armazém] " + why)
                        .withStyle(net.minecraft.ChatFormatting.RED));
                send(p);
                return;
            }
            if (shift) {
                p.getInventory().add(got);
            } else {
                if (button == 1 && got.getCount() > 1) {
                    int keep = (got.getCount() + 1) / 2;
                    putBack(p, handlers, got.split(got.getCount() - keep));
                }
                m.setCarried(got);
                got = ItemStack.EMPTY;
            }
            putBack(p, handlers, got);
        }
        m.broadcastChanges();
        send(p);
    }

    private static void putBack(ServerPlayer p, List<IItemHandler> handlers, ItemStack stack) {
        if (stack.isEmpty()) return;
        ItemStack back = StorageAccess.insert(handlers, stack, false);
        if (!back.isEmpty() && !p.getInventory().add(back)) p.drop(back, false);
    }

    // ---------------------------------------------------------------- pastas

    public static void select(ServerPlayer p, int folder) {
        StorageMenu m = menu(p);
        if (m == null) return;
        StorageLinks.Dim d = dim(p);
        m.folder = folder == ALL || d.folder(folder) != null ? folder : ALL;
        d.view = m.folder;
        StorageLinks.get(p.server).setDirty();
        send(p);
    }

    public static void create(ServerPlayer p) {
        StorageMenu m = menu(p);
        if (m == null) return;
        StorageLinks.Dim d = dim(p);
        StorageLinks.Folder f = d.create(null);
        d.target = f.id;
        d.view = f.id;
        m.folder = f.id;
        StorageLinks.get(p.server).setDirty();
        Network.feedback(p, true, "Pasta criada. Agache + botão direito nos baús para ligar nela.");
        send(p);
    }

    public static void rename(ServerPlayer p, int folder, String name) {
        StorageLinks.Folder f = dim(p).folder(folder);
        String clean = name.replaceAll("\\p{Cntrl}", "").trim();
        if (menu(p) == null || f == null || clean.isEmpty()) return;
        f.name = clean.length() > MAX_NAME ? clean.substring(0, MAX_NAME) : clean;
        StorageLinks.get(p.server).setDirty();
        send(p);
    }

    /** Apaga a pasta e desliga os blocos dela (os baús e itens continuam no mundo). */
    public static void delete(ServerPlayer p, int folder) {
        StorageMenu m = menu(p);
        StorageLinks.Dim d = dim(p);
        StorageLinks.Folder f = d.folder(folder);
        if (m == null || f == null) return;
        d.folders.remove(f);
        if (d.target == folder) d.target = StorageLinks.NEW_FOLDER;
        if (m.folder == folder) m.folder = ALL;
        d.view = m.folder;
        StorageLinks.get(p.server).setDirty();
        Network.feedback(p, true, "Pasta «" + f.name + "» apagada (" + f.blocks.size() + " blocos desligados).");
        send(p);
    }

    /** Marca (ou desmarca) a pasta que recebe os próximos blocos ligados com o cristal. */
    public static void target(ServerPlayer p, int folder) {
        StorageLinks.Dim d = dim(p);
        if (menu(p) == null || d.folder(folder) == null) return;
        d.target = d.target == folder ? StorageLinks.NEW_FOLDER : folder;
        StorageLinks.get(p.server).setDirty();
        send(p);
    }
}
