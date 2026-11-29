package com.superpowermod.mixin;

import com.superpowermod.ability.AbilityManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla servers disconnect a survival player who stays in the air ("Flying is not enabled on this
 * server"). This keeps that timer at zero, but only for players the mod itself is flying or carrying.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class FlyingKickMixin {
	@Shadow
	public ServerPlayer player;

	@Shadow
	private int aboveGroundTickCount;

	@Inject(method = "tick", at = @At("HEAD"))
	private void superpowermod$allowAbilityFlight(CallbackInfo ci) {
		if (AbilityManager.isAirborneByAbility(player.getUUID())) {
			aboveGroundTickCount = 0;
		}
	}
}
