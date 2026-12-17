package io.github.raffasanttos.aincradmarket.mixin;

import io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.PowderSnowBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Passo de Neve: o jogador anda sobre a neve fofa como se usasse botas de couro. */
@Mixin(PowderSnowBlock.class)
public abstract class PowderSnowBlockMixin {
    @Inject(method = "canEntityWalkOnPowderSnow", at = @At("HEAD"), cancellable = true)
    private static void aincradmarket$snowStep(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (UniqueEffects.snowStep(entity)) cir.setReturnValue(true);
    }
}
