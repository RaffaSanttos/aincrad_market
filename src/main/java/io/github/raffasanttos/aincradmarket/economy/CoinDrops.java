package io.github.raffasanttos.aincradmarket.economy;

import io.github.raffasanttos.aincradmarket.Config;
import io.github.raffasanttos.aincradmarket.progression.KillXp;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDropsEvent;

/**
 * Moedas de Col caindo de inimigos mortos por jogadores (ou pelos companheiros deles).
 * Valor proporcional à vida máxima; elites e bosses sempre largam e largam mais.
 */
public final class CoinDrops {
    private CoinDrops() {}

    public static void onDrops(LivingDropsEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || victim instanceof Player) return;
        if (!(killer(event) instanceof ServerPlayer)) return;

        KillXp.Kind kind = KillXp.kind(victim);
        if (kind == KillXp.Kind.PASSIVE) return;
        long col = amount(victim, kind, victim.getRandom().nextDouble(), victim.getRandom().nextDouble());
        if (col <= 0) return;
        for (ItemStack s : ColCoins.split(col)) {
            event.getDrops().add(new ItemEntity(victim.level(), victim.getX(), victim.getY() + 0.5, victim.getZ(), s));
        }
    }

    /** Quanto cai: roll decide se cai (comuns), spread sorteia entre 50% e 150%. Público para os testes. */
    public static long amount(LivingEntity victim, KillXp.Kind kind, double roll, double spread) {
        double mult = switch (kind) {
            case PASSIVE -> 0.0;
            case ENEMY -> roll < Config.COIN_DROP_CHANCE.get() ? 1.0 : 0.0;
            case ELITE -> Config.COIN_DROP_ELITE.get();
            case BOSS -> Config.COIN_DROP_BOSS.get();
        };
        if (mult <= 0) return 0;
        double base = victim.getMaxHealth() * Config.COIN_DROP_PER_HEALTH.get() * mult;
        return Math.max(kind == KillXp.Kind.ENEMY ? 0 : 1, Math.round(base * (0.5 + spread)));
    }

    private static Object killer(LivingDropsEvent event) {
        var src = event.getSource().getEntity();
        if (src instanceof ServerPlayer sp && !(src instanceof FakePlayer)) return sp;
        if (src instanceof net.minecraft.world.entity.OwnableEntity own && own.getOwner() instanceof ServerPlayer sp
                && !(sp instanceof FakePlayer)) return sp;
        return event.getEntity().getKillCredit() instanceof ServerPlayer sp && !(sp instanceof FakePlayer) ? sp : null;
    }
}
