package com.superpowermod.client;

import com.zigythebird.playeranimcore.animation.AnimationData;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractModifier;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import org.jetbrains.annotations.NotNull;

/**
 * Tilts the whole body on top of the flight animation: nose up or down with the camera when stretched
 * out at speed, and banking into turns.
 */
final class FlightLeanModifier extends AbstractModifier {
	private final int entityId;
	private float partialTick;

	FlightLeanModifier(int entityId) {
		this.entityId = entityId;
	}

	@Override
	public void setupAnim(AnimationData state) {
		partialTick = state.getPartialTick();
		super.setupAnim(state);
	}

	@Override
	public PlayerAnimBone get3DTransform(@NotNull PlayerAnimBone bone) {
		PlayerAnimBone result = super.get3DTransform(bone);

		if (result.getName().equals("body")) {
			// positive x leans forward, negative z banks to the right
			result.rotX += (float) Math.toRadians(ClientCues.leanPitch(entityId, partialTick));
			result.rotZ += (float) Math.toRadians(ClientCues.leanRoll(entityId, partialTick));
		}

		return result;
	}
}
