package io.github.raffasanttos.aincradmarket.mixin;

import io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Passo de Neve: o jogador não congela na neve fofa. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityFreezeMixin {
    @Inject(method = "canFreeze", at = @At("HEAD"), cancellable = true)
    private void aincradmarket$noFreeze(CallbackInfoReturnable<Boolean> cir) {
        if (UniqueEffects.snowStep((LivingEntity) (Object) this)) cir.setReturnValue(false);
    }
}
