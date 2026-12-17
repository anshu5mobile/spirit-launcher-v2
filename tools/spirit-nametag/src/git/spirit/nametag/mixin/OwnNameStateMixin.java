package git.spirit.nametag.mixin;

import git.spirit.nametag.SpiritNametag;
import net.minecraft.class_10017;
import net.minecraft.class_1297;
import net.minecraft.class_243;
import net.minecraft.class_310;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Second way to get the same result, for Minecraft 1.21.2 and newer where the name tag is part of the render state:
 * after EntityRenderer.updateRenderState (class_897.method_62354) has run, if it left the name of the camera entity
 * empty, fill in the name and a position above the head. class_10017 = EntityRenderState,
 * field_53337 = displayName, field_53338 = nameLabelPos, field_53330 = height.
 */
@Mixin(targets = "net.minecraft.class_897", priority = 100)
public class OwnNameStateMixin {
    @Inject(method = "method_62354(Lnet/minecraft/class_1297;Lnet/minecraft/class_10017;F)V", at = @At("TAIL"), require = 0, remap = false)
    private void spirit$ownNameState(class_1297 entity, class_10017 state, float tickProgress, CallbackInfo ci) {
        if(!SpiritNametag.nametagOn() || entity != class_310.method_1551().method_1560()) return;
        if(state.field_53337 == null) state.field_53337 = entity.method_5476();
        if(state.field_53338 == null) state.field_53338 = new class_243(0.0, state.field_53330, 0.0);
        SpiritNametag.firstHit("updateRenderState");
    }
}
