package io.github.raffasanttos.aincradmarket.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;

/** Estado do mercado no cliente: saldo e a última mensagem do servidor. */
public final class ClientMarket {
    private static long balance;
    private static String message = "";
    private static boolean messageOk;
    private static long messageTime;

    private ClientMarket() {}

    public static long balance() {
        return balance;
    }

    public static void setBalance(long col) {
        balance = col;
    }

    public static void open(BlockPos pos, String clerk, boolean repair) {
        message = "";
        Minecraft.getInstance().setScreen(new MarketScreen(pos, clerk, repair));
    }

    /** Ofertas do mercador ambulante: abre a tela, ou atualiza a que já está aberta. */
    public static void merchant(int entityId, java.util.List<io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.Offer> offers, boolean refresh) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MerchantScreen ms && ms.entityId() == entityId) {
            ms.setOffers(offers);
        } else if (!refresh) {
            message = "";
            mc.setScreen(new MerchantScreen(entityId, offers));
        }
    }

    /** Último conteúdo do armazém recebido (a tela pode abrir depois do pacote). */
    public static io.github.raffasanttos.aincradmarket.net.Network.StorageView storageView;

    public static void storage(io.github.raffasanttos.aincradmarket.net.Network.StorageView view) {
        storageView = view;
        if (Minecraft.getInstance().screen instanceof StorageScreen ss) ss.setView(view);
    }

    public static void feedback(boolean ok, String msg) {
        message = msg;
        messageOk = ok;
        messageTime = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        mc.getSoundManager().play(SimpleSoundInstance.forUI(
                ok ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.NOTE_BLOCK_BASS.value(), ok ? 1.2F : 0.6F));
        if (!(mc.screen instanceof MarketScreen) && !(mc.screen instanceof MerchantScreen) && !(mc.screen instanceof StorageScreen) && mc.player != null) {
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(msg), true);
        }
    }

    public static String message() {
        return System.currentTimeMillis() - messageTime < 5000 ? message : "";
    }

    public static boolean messageOk() {
        return messageOk;
    }
}
