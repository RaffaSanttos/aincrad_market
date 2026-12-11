package io.github.raffasanttos.aincradmarket.compat;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.math.BigInteger;

/**
 * Lê e zera o EMC guardado do jogador no ProjectE, por reflexão (a API do ProjectE:
 * PECapabilities.KNOWLEDGE_CAPABILITY → IKnowledgeProvider.getEmc/setEmc/syncEmc).
 */
public final class ProjectEConversion {
    private static Capability<?> cap;
    private static Method getEmc, setEmc, syncEmc;
    private static boolean checked;

    private ProjectEConversion() {}

    public static boolean available() {
        if (!checked) {
            checked = true;
            if (ModList.get().isLoaded("projecte")) {
                try {
                    Class<?> caps = Class.forName("moze_intel.projecte.api.capabilities.PECapabilities");
                    cap = (Capability<?>) caps.getField("KNOWLEDGE_CAPABILITY").get(null);
                    Class<?> provider = Class.forName("moze_intel.projecte.api.capabilities.IKnowledgeProvider");
                    getEmc = provider.getMethod("getEmc");
                    setEmc = provider.getMethod("setEmc", BigInteger.class);
                    syncEmc = provider.getMethod("syncEmc", ServerPlayer.class);
                } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
                    AincradMarket.LOG.warn("Aincrad Market: não consegui ler o EMC do ProjectE", e);
                    cap = null;
                }
            }
        }
        return cap != null;
    }

    private static Object knowledge(ServerPlayer p) {
        return available() ? p.getCapability(cap).resolve().orElse(null) : null;
    }

    /** EMC guardado, ou null se o ProjectE não está instalado. */
    public static BigInteger emc(ServerPlayer p) {
        Object k = knowledge(p);
        if (k == null) return null;
        try {
            return (BigInteger) getEmc.invoke(k);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Zera o EMC e avisa o cliente do ProjectE. */
    public static boolean clear(ServerPlayer p) {
        Object k = knowledge(p);
        if (k == null) return false;
        try {
            setEmc.invoke(k, BigInteger.ZERO);
            syncEmc.invoke(k, p);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }
}
