package io.github.raffasanttos.aincradmarket.mixin;

import io.github.raffasanttos.aincradmarket.progression.skills.TreeXp;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Bloco quebrado por uma entidade que não é jogador (o aldeão do MCA cortando árvore ou colhendo usa este caminho):
 * se ela for companheira de alguém, o Artesão do dono sobe, como se ele tivesse quebrado.
 */
@Mixin(Level.class)
public abstract class LevelDestroyBlockMixin {
    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z", at = @At("HEAD"))
    private void aincradmarket$companionBreak(BlockPos pos, boolean drop, Entity breaker, int recursion, CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        if (breaker == null || self.isClientSide) return;
        var state = self.getBlockState(pos);
        if (!state.isAir()) TreeXp.onEntityBreak(breaker, state);
    }
}
