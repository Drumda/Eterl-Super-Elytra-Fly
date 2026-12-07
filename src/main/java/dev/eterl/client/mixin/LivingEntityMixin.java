package dev.eterl.client.mixin;

import dev.eterl.client.modules.ESuperElytraFly;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public class LivingEntityMixin {

    @Unique
    private boolean omsentPrevFallFlying = false;

    @Inject(method = "isFallFlying", at = @At("TAIL"), cancellable = true)
    private void omsent$recastOnLand(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this != Minecraft.getInstance().player) {
            return;
        }

        boolean fallFlying = cir.getReturnValue();
        ESuperElytraFly module = Modules.get().get(ESuperElytraFly.class);

        if (omsentPrevFallFlying && !fallFlying && module != null && module.shouldRecastOnLand()) {
            cir.setReturnValue(module.recastElytra());
        }

        omsentPrevFallFlying = fallFlying;
    }
}
