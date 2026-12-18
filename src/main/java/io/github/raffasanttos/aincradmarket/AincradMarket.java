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
 * Progressão: LV no estilo SAO (pacote progression), sem teto, separado do XP vanilla.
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
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.AddReloadListenerEvent e) ->
                e.addListener(new io.github.raffasanttos.aincradmarket.progression.skills.TreeDefs.Loader()));
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.AddReloadListenerEvent e) ->
                e.addListener(new io.github.raffasanttos.aincradmarket.progression.rare.RareSkills.Loader()));
        // Habilidades raras (Weapons of Miracles): troféus de chefe, façanhas, tesouros e o livro aleatório sem elas.
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.rare.RareSkillEvents::onJoin);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.rare.RareSkillEvents::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.rare.RareSkillEvents::onHurt);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.rare.RareSkillEvents::onDeath);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOW,
                io.github.raffasanttos.aincradmarket.progression.rare.RareSkillEvents::onDrops);
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.compat.ColonySafety::onFinalizeSpawn);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.compat.ColonySafety::onJoin);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,
                io.github.raffasanttos.aincradmarket.progression.KillXp::onDeath);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.WeaponRequirements::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,
                io.github.raffasanttos.aincradmarket.progression.Leveling::onVanillaXp);
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                io.github.raffasanttos.aincradmarket.progression.Attributes.apply(p);
                io.github.raffasanttos.aincradmarket.progression.Leveling.sync(p);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            io.github.raffasanttos.aincradmarket.progression.WeaponRequirements.forget(e.getEntity().getUUID());
            io.github.raffasanttos.aincradmarket.progression.skills.TreeXp.forget(e.getEntity().getUUID());
            io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.forget(e.getEntity().getUUID());
            io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects.forget(e.getEntity().getUUID());
        });
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.skills.TreeXp::onDamage);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onHurt);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOW, io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onDamage);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onDrops);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.economy.CoinDrops::onDrops);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onEffect);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onEat);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onXpPickup);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onBreakSpeed);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onBreak);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onImpact);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onDrink);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onPearl);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects::onCraft);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.skills.TreeXp::onShieldBlock);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.skills.TreeXp::onBreak);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.skills.TreeXp::onCraft);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.skills.TreeXp::onSmelt);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.skills.TreeXp::onRightClickBlock);
        MinecraftForge.EVENT_BUS.addListener(io.github.raffasanttos.aincradmarket.progression.skills.TreeXp::onPlayerTick);
    }

    private void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            Network.register();
            io.github.raffasanttos.aincradmarket.progression.ProgressionNetwork.register();
        });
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
            // Árvores mudadas no /reload: definições novas, bônus refeitos e estado novo para todos.
            for (ServerPlayer p : event.getPlayerList().getPlayers()) {
                io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.syncDefs(p);
                io.github.raffasanttos.aincradmarket.progression.Attributes.apply(p);
                io.github.raffasanttos.aincradmarket.progression.Leveling.sync(p);
            }
        } else {
            Network.syncTo(player);
            io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.syncDefs(player);
        }
    }

    private void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            Col.sync(p);
            io.github.raffasanttos.aincradmarket.progression.Leveling.onLogin(p);
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        MarketCommand.register(event.getDispatcher(), event.getBuildContext());
        io.github.raffasanttos.aincradmarket.command.AincradCommand.register(event.getDispatcher());
    }
}
