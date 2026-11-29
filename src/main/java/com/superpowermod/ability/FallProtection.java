package com.superpowermod.ability;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Stops ability launches from causing fall damage until the player is safely back on the ground. */
final class FallProtection {
	private static final int MAX_TICKS = 20 * 20;
	private static final int TICKS_AFTER_LANDING = 10;
	/** A launch needs a few ticks to leave the ground before "on ground" means "landed". */
	private static final int TAKEOFF_TICKS = 10;

	private static final class Grace {
		final LivingEntity subject;
		int age;
		int grounded;

		Grace(LivingEntity subject) {
			this.subject = subject;
		}
	}

	private static final Map<UUID, Grace> PROTECTED = new HashMap<>();

	private FallProtection() {
	}

	/** Works for players, and for creatures that were being carried. */
	static void protect(LivingEntity entity) {
		PROTECTED.put(entity.getUUID(), new Grace(entity));
		entity.resetFallDistance();
	}

	static boolean isProtected(UUID entityId) {
		return PROTECTED.containsKey(entityId);
	}

	static void tick(MinecraftServer server) {
		PROTECTED.entrySet().removeIf(entry -> {
			Grace grace = entry.getValue();
			LivingEntity entity = grace.subject;

			if (entity instanceof ServerPlayer) {
				entity = server.getPlayerList().getPlayer(entry.getKey());

				// logged out in mid-air: keep waiting, so they are still protected when they return
				if (entity == null) return false;
			} else if (entity.isRemoved()) {
				return true;
			}

			if (!entity.isAlive() || ++grace.age > MAX_TICKS) {
				return true;
			}

			// Somebody still in an ability keeps protection, for example while held in the air.
			boolean landed = (entity.onGround() || entity.isInWater())
					&& grace.age > TAKEOFF_TICKS
					&& !AbilityManager.isBusy(entry.getKey());
			grace.grounded = landed ? grace.grounded + 1 : 0;

			if (grace.grounded > TICKS_AFTER_LANDING) {
				entity.resetFallDistance();
				return true;
			}

			return false;
		});
	}

	static void clear() {
		PROTECTED.clear();
	}
}
