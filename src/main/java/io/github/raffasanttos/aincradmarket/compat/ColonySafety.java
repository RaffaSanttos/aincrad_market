package io.github.raffasanttos.aincradmarket.compat;

import io.github.raffasanttos.aincradmarket.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;

/**
 * Colônias seguras: mob hostil não nasce sozinho dentro da área de uma colônia do MineColonies
 * (os chunks reivindicados). Só barra o nascimento natural, de geração de chunk e de patrulha:
 * os ataques de bárbaros/piratas, os spawners e quem entra andando continuam. Sem dependência do jar.
 */
public final class ColonySafety {
    private static boolean tried;
    private static Method getInstance, getIColony;

    private ColonySafety() {}

    private static boolean init() {
        if (tried) return getIColony != null;
        tried = true;
        if (!ModList.get().isLoaded("minecolonies")) return false;
        try {
            Class<?> mgr = Class.forName("com.minecolonies.api.colony.IColonyManager");
            getInstance = mgr.getMethod("getInstance");
            getIColony = mgr.getMethod("getIColony", Level.class, BlockPos.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            com.mojang.logging.LogUtils.getLogger().warn("Colônias seguras desligadas: o MineColonies mudou ({})", e.toString());
            getIColony = null;
        }
        return getIColony != null;
    }

    /** true se o ponto está dentro de alguma colônia. */
    public static boolean inColony(Level level, BlockPos pos) {
        if (!init()) return false;
        try {
            return getIColony.invoke(getInstance.invoke(null), level, pos) != null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    static boolean blocks(MobSpawnType type) {
        return type == MobSpawnType.NATURAL || type == MobSpawnType.CHUNK_GENERATION || type == MobSpawnType.PATROL;
    }

    /**
     * O MCA troca o zumbi-aldeão do Minecraft pelo dele direto ao entrar no mundo, sem passar pelo FinalizeSpawn.
     * Barra esses na colônia também (só os novos, nunca os que estavam salvos no chunk).
     */
    public static void onJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || e.loadedFromDisk() || !Config.SAFE_COLONIES.get()) return;
        var entity = e.getEntity();
        if (entity.getType().getCategory() != MobCategory.MONSTER) return;
        var key = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (key == null || !"mca".equals(key.getNamespace())) return;
        if (inColony(e.getLevel(), entity.blockPosition())) e.setCanceled(true);
    }

    public static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn e) {
        if (!Config.SAFE_COLONIES.get() || !blocks(e.getSpawnType())) return;
        if (e.getEntity().getType().getCategory() != MobCategory.MONSTER) return;
        if (inColony(e.getLevel().getLevel(), BlockPos.containing(e.getX(), e.getY(), e.getZ()))) e.setSpawnCancelled(true);
    }
}
