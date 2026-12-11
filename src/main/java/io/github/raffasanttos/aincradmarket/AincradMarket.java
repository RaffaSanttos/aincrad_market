package io.github.raffasanttos.aincradmarket;

import com.mojang.logging.LogUtils;
import io.github.raffasanttos.aincradmarket.command.MarketCommand;
import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.item.HiringLetterItem;
import io.github.raffasanttos.aincradmarket.registry.ModRegistry;
import io.github.raffasanttos.aincradmarket.net.Network;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * Aincrad Market: economia no estilo SAO para substituir o ProjectE.
 * Fase 1: valor de cada item pelas receitas (base do ProjectE), comandos e tooltip.
 * Fase 2: saldo em Col, Balcão do Mercado com atendente aldeão, tela de compra e venda.
 */
@Mod(AincradMarket.MOD_ID)
public class AincradMarket {
    public static final String MOD_ID = "aincradmarket";
    public static final Logger LOG = LogUtils.getLogger();

    public AincradMarket() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(this::setup);
        ModRegistry.register(modBus);
        MinecraftForge.EVENT_BUS.addListener(HiringLetterItem::onEntityInteract);
        MinecraftForge.EVENT_BUS.addListener(this::onLogin);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant::onJoin);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant::onInteract);
        MinecraftForge.EVENT_BUS.addListener(this::onServerStarted);
        MinecraftForge.EVENT_BUS.addListener(this::onServerStopped);
        MinecraftForge.EVENT_BUS.addListener(this::onDatapackSync);
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
    }

    private void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(Network::register);
    }

    private void onServerStarted(ServerStartedEvent event) {
        Values.recompute(event.getServer());
    }

    private void onServerStopped(ServerStoppedEvent event) {
        Values.clear();
    }

    /** Depois de um /reload (player == null) recalcula e manda a todos; quem entra recebe a tabela. */
    private void onDatapackSync(OnDatapackSyncEvent event) {
        ServerPlayer player = event.getPlayer();
        if (player == null) {
            Values.recompute(event.getPlayerList().getServer());
            Network.syncAll();
        } else {
            Network.syncTo(player);
        }
    }

    private void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) Col.sync(p);
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        MarketCommand.register(event.getDispatcher(), event.getBuildContext());
    }
}
