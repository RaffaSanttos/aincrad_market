package io.github.raffasanttos.aincradmarket.compat;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.block.MarketCounterBlock;
import io.github.raffasanttos.aincradmarket.block.MarketCounterBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

/** Jade (opcional): no balcão mostra o atendente, se ele está perto, e como abrir a loja. */
@WailaPlugin
public class JadePlugin implements IWailaPlugin {
    static final ResourceLocation UID = new ResourceLocation(AincradMarket.MOD_ID, "market_counter");

    @Override
    public void register(IWailaCommonRegistration reg) {
        reg.registerBlockDataProvider(CounterProvider.INSTANCE, MarketCounterBlockEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration reg) {
        reg.registerBlockComponent(CounterProvider.INSTANCE, MarketCounterBlock.class);
    }

    enum CounterProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof MarketCounterBlockEntity counter) {
                data.putBoolean("HasClerk", counter.hasClerk());
                data.putBoolean("ClerkHere", counter.findClerk() != null);
                data.putString("ClerkName", counter.clerkName());
            }
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            if (!data.contains("HasClerk")) return;
            if (!data.getBoolean("HasClerk")) {
                tooltip.add(Component.literal("Sem atendente: use uma Carta de Contratação").withStyle(ChatFormatting.RED));
                return;
            }
            String name = data.getString("ClerkName");
            if (data.getBoolean("ClerkHere")) {
                tooltip.add(Component.literal("Atendente: " + name).withStyle(ChatFormatting.GREEN));
                tooltip.add(Component.literal("[Botão direito] Ver mercadorias").withStyle(ChatFormatting.GRAY));
            } else {
                tooltip.add(Component.literal("Atendente " + name + " está longe").withStyle(ChatFormatting.RED));
            }
        }

        @Override
        public ResourceLocation getUid() {
            return UID;
        }
    }
}
