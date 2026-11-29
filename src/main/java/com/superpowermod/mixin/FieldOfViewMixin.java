package com.superpowermod.mixin;

import com.superpowermod.client.ClientFlight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public abstract class FieldOfViewMixin {
	// require = 0: if another mod rewrites this method, the effect is skipped instead of crashing the game
	@Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true, require = 0)
	private void superpowermod$flightSpeed(boolean firstPerson, float effectScale,
			CallbackInfoReturnable<Float> cir) {
		float boost = ClientFlight.fovBoost();

		// the game's own "FOV Effects" slider scales this too
		if (boost > 0.001F && (Object) this == Minecraft.getInstance().player) {
			cir.setReturnValue(cir.getReturnValueF() * (1 + boost * effectScale));
		}
	}
}
