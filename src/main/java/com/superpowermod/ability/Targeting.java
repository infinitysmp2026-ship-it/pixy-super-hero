package com.superpowermod.ability;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.function.Predicate;

final class Targeting {
	/** Extra margin around hitboxes, so grabbing a moving player is not frustrating. */
	private static final double AIM_ASSIST = 0.45;

	private Targeting() {
	}

	/** How close somebody must be to be picked up without being aimed at. */
	private static final double NEARBY = 2.5;

	/**
	 * Somebody to carry: the nearest suitable creature under the crosshair, or failing that the closest
	 * one right next to the carrier, since precise aiming is awkward in the air.
	 */
	static LivingEntity findPassenger(ServerPlayer carrier, double range, Predicate<LivingEntity> suitable) {
		ServerLevel level = (ServerLevel) carrier.level();
		Vec3 eye = carrier.getEyePosition();
		Vec3 end = eye.add(carrier.getLookAngle().scale(range));

		LivingEntity aimed = null;
		LivingEntity near = null;
		double aimedDistance = Double.MAX_VALUE;
		double nearDistance = Math.min(NEARBY, range) * Math.min(NEARBY, range);

		for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class,
				carrier.getBoundingBox().inflate(range + 1))) {
			if (!suitable.test(candidate)) continue;

			HitResult wall = level.clip(new ClipContext(eye, candidate.getBoundingBox().getCenter(),
					ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, carrier));

			if (wall.getType() != HitResult.Type.MISS) continue;

			AABB box = candidate.getBoundingBox().inflate(AIM_ASSIST * 2);
			Optional<Vec3> hit = box.contains(eye) ? Optional.of(eye) : box.clip(eye, end);

			if (hit.isPresent() && eye.distanceToSqr(hit.get()) < aimedDistance) {
				aimed = candidate;
				aimedDistance = eye.distanceToSqr(hit.get());
			}

			double distance = carrier.position().distanceToSqr(candidate.position());

			if (distance < nearDistance) {
				near = candidate;
				nearDistance = distance;
			}
		}

		return aimed != null ? aimed : near;
	}

	/** The nearest player under the crosshair within range and not behind a wall, or null. */
	static ServerPlayer findPlayer(ServerPlayer caster, double range) {
		ServerLevel level = (ServerLevel) caster.level();
		Vec3 eye = caster.getEyePosition();
		Vec3 end = eye.add(caster.getLookAngle().scale(range));

		ServerPlayer best = null;
		double bestDistance = Double.MAX_VALUE;

		for (ServerPlayer candidate : level.players()) {
			if (candidate == caster || !candidate.isAlive() || candidate.isSpectator()) continue;

			AABB box = candidate.getBoundingBox().inflate(AIM_ASSIST);
			Optional<Vec3> hit = box.contains(eye) ? Optional.of(eye) : box.clip(eye, end);

			if (hit.isEmpty()) continue;

			double distance = eye.distanceToSqr(hit.get());

			if (distance >= bestDistance) continue;

			HitResult wall = level.clip(new ClipContext(eye, candidate.getBoundingBox().getCenter(),
					ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));

			if (wall.getType() != HitResult.Type.MISS) continue;

			best = candidate;
			bestDistance = distance;
		}

		return best;
	}
}
