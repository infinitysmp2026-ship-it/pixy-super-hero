package com.superpowermod.client;

import com.superpowermod.common.CarryPath;
import com.superpowermod.common.Cue;
import com.superpowermod.common.GripPath;
import com.superpowermod.common.GripPositions;
import com.superpowermod.common.Timing;
import com.superpowermod.network.CuePayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** What each visible player is doing, and everything that has to follow from it every tick. */
final class ClientCues {
	private static final class State {
		final Cue cue;
		final int partnerId;
		int age;
		/** False until the player entity exists on this client and the animation has started. */
		boolean started;
		float flightYaw = Float.NaN;
		/** Ticks in a row the entity has not been found on this client. */
		int missing;
		/** For a carried passenger: true while still being pulled into place. */
		boolean pickingUp;
		/** For a carried passenger: 0 hanging in front, 1 slung underneath. */
		double carryBlend;
		/** Body tilt in degrees on top of the animation, with last tick's values for smooth drawing. */
		float pitch;
		float pitchBefore;
		float roll;
		float rollBefore;
		float lastYaw = Float.NaN;

		State(Cue cue, int partnerId, int age) {
			this.cue = cue;
			this.partnerId = partnerId;
			this.age = age;
		}
	}

	private static final Map<Integer, State> STATES = new HashMap<>();
	/** An ongoing cue is dropped when its entity has been gone this long. */
	private static final int MISSING_LIMIT = 40;
	private static final float MAX_ROLL = 35;

	private ClientCues() {
	}

	static Cue cueOf(int entityId) {
		State state = STATES.get(entityId);
		return state == null ? Cue.STOP : state.cue;
	}

	static void receive(CuePayload payload) {
		Cue cue = Cue.byId(payload.cue());
		State previous = STATES.get(payload.entityId());
		State state = new State(cue, payload.partnerId(), payload.age());

		if (previous != null) {
			state.flightYaw = previous.flightYaw;
			state.carryBlend = previous.carryBlend;
			state.pitch = previous.pitch;
			state.pitchBefore = previous.pitchBefore;
			state.roll = previous.roll;
			state.rollBefore = previous.rollBefore;
			state.lastYaw = previous.lastYaw;
		}

		if (cue.isCarried()) {
			state.pickingUp = previous == null || !previous.cue.isCarried() || previous.pickingUp;
		}

		STATES.put(payload.entityId(), state);
		start(Minecraft.getInstance(), payload.entityId(), state);
	}

	private static void start(Minecraft client, int entityId, State state) {
		if (client.level == null) return;

		Entity entity = client.level.getEntity(entityId);

		if (entity == null) return;

		// creatures can be carried, but only players have animations
		if (entity instanceof AbstractClientPlayer player) {
			ClientAnimations.play(player, state.cue, state.age);
		}

		state.started = true;

		if (state.cue == Cue.STOP) {
			STATES.remove(entityId);
		}
	}

	/** Runs before the player moves: releases movement keys while an ability has control. */
	static void startTick(Minecraft client) {
		if (client.player == null) return;

		State state = STATES.get(client.player.getId());

		if (state == null || !state.cue.locksMovement(state.age)) return;

		if (state.cue.plantsFeet(state.age)) {
			// removes leftover sliding and pushes from other hitboxes
			Vec3 velocity = client.player.getDeltaMovement();
			client.player.setDeltaMovement(0, velocity.y, 0);
		}

		Options options = client.options;

		for (KeyMapping key : new KeyMapping[] {
				options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyJump, options.keyShift,
				options.keySprint
		}) {
			key.setDown(false);
		}
	}

	/** Runs after all entities have moved, so these positions are the ones that get drawn. */
	static void endTick(Minecraft client) {
		Iterator<Map.Entry<Integer, State>> iterator = STATES.entrySet().iterator();

		while (iterator.hasNext()) {
			Map.Entry<Integer, State> entry = iterator.next();
			State state = entry.getValue();
			state.age++;

			Entity entity = client.level.getEntity(entry.getKey());
			state.missing = entity == null ? state.missing + 1 : 0;

			if (state.age > state.cue.maxTicks() || (state.cue.isOngoing() && state.missing > MISSING_LIMIT)) {
				if (entity instanceof AbstractClientPlayer player) {
					ClientAnimations.play(player, Cue.STOP, 0);
				}

				iterator.remove();
				continue;
			}

			if (entity == null) continue;

			if (!state.started) {
				if (entity instanceof AbstractClientPlayer player) {
					ClientAnimations.play(player, state.cue, state.age);
				}

				state.started = true;
			}

			if (state.cue.isCarried()) {
				rideAlong(client, entity, state);
			} else if (entity instanceof AbstractClientPlayer player) {
				apply(client, player, state);
			}
		}
	}

	/** Places a passenger relative to their carrier, on every client, so everyone sees the same thing. */
	private static void rideAlong(Minecraft client, Entity passenger, State state) {
		Entity carrier = client.level.getEntity(state.partnerId);

		if (carrier == null) return;

		state.carryBlend = CarryPath.blend(state.carryBlend, state.cue == Cue.FLIGHT_CARRIED_FAST);
		Vec3 place = GripPositions.resolve(client.level, passenger, carrier.position(), carrier.getYRot(),
				CarryPath.offset(state.carryBlend, carrier.getXRot()));

		if (state.pickingUp) {
			if (state.age < Timing.GRAB_REACH) {
				Vec3 from = new Vec3(passenger.xo, passenger.yo, passenger.zo);
				place = from.lerp(place, 1.0 / (Timing.GRAB_REACH - state.age + 1));
			} else {
				state.pickingUp = false;
			}
		}

		passenger.setPos(place.x, place.y, place.z);
		passenger.setDeltaMovement(Vec3.ZERO);

		if (passenger instanceof LivingEntity living) {
			living.yBodyRot = carrier.getYRot();
			living.yBodyRotO = carrier.getYRot();
		}

		tilt(state, carrier, state.cue.isStreamlined());
	}

	/** Eases the extra body tilt towards what the camera and the turning rate call for. */
	private static void tilt(State state, Entity steering, boolean streamlined) {
		float yaw = steering.getYRot();
		float turned = Float.isNaN(state.lastYaw) ? 0 : Mth.wrapDegrees(yaw - state.lastYaw);
		state.lastYaw = yaw;

		float wantedPitch = streamlined ? steering.getXRot() : 0;
		// negative rolls to the right, into a turn towards increasing yaw
		float wantedRoll = -Mth.clamp(turned * (streamlined ? 4.0F : 1.5F), -MAX_ROLL, MAX_ROLL);

		state.pitchBefore = state.pitch;
		state.rollBefore = state.roll;
		state.pitch += (wantedPitch - state.pitch) * 0.35F;
		state.roll += (wantedRoll - state.roll) * 0.2F;
	}

	static float leanPitch(int entityId, float partialTick) {
		State state = STATES.get(entityId);
		return state == null ? 0 : Mth.lerp(partialTick, state.pitchBefore, state.pitch);
	}

	static float leanRoll(int entityId, float partialTick) {
		State state = STATES.get(entityId);
		return state == null ? 0 : Mth.lerp(partialTick, state.rollBefore, state.roll);
	}

	private static void apply(Minecraft client, AbstractClientPlayer player, State state) {
		switch (state.cue) {
			case SLAM_JUMP, SLAM_FALL, SLAM_LAND, TITAN_GRAB, TITAN_THROW ->
					// the body faces where the hero is looking, so poses point at the target
					faceBody(player, player.getYRot());
			case TARGET_HELD -> holdInHand(client, player, state);
			case TARGET_FLYING -> {
				Vec3 moved = new Vec3(player.getX() - player.xo, 0, player.getZ() - player.zo);

				if (moved.lengthSqr() > 0.04) {
					// turn the back towards the direction of travel
					state.flightYaw = (float) Math.toDegrees(Math.atan2(-moved.x, moved.z)) + 180;
				}

				if (!Float.isNaN(state.flightYaw)) faceBody(player, state.flightYaw);
			}
			case TARGET_LAND -> {
				if (!Float.isNaN(state.flightYaw)) faceBody(player, state.flightYaw);
			}
			case FLIGHT_TAKEOFF, FLIGHT_HOVER, FLIGHT_CRUISE, FLIGHT_SONIC, FLIGHT_DESCEND, FLIGHT_CARRY,
					FLIGHT_CARRY_FAST -> {
				faceBody(player, player.getYRot());
				tilt(state, player, state.cue.isStreamlined());
				FlightSounds.keepPlaying(client, player);
			}
			case FLIGHT_LAND -> {
				faceBody(player, player.getYRot());
				tilt(state, player, false);
			}
			default -> {
			}
		}

		ClientEffects.trail(client, player, state.cue, state.age);
	}

	private static void holdInHand(Minecraft client, AbstractClientPlayer target, State state) {
		Entity holder = client.level.getEntity(state.partnerId);

		if (holder == null) return;

		State holderState = STATES.get(state.partnerId);
		GripPath.Offset offset = holderState != null && holderState.cue == Cue.TITAN_THROW
				? GripPath.throwing(holderState.age)
				: GripPath.holding(state.age);

		Vec3 hand = GripPositions.resolve(client.level, target, holder.position(), holder.getYRot(), offset);

		if (state.age < Timing.GRAB_REACH && holderState != null && holderState.cue == Cue.TITAN_GRAB) {
			// pulled into the grip over the first few ticks instead of jumping there
			Vec3 from = new Vec3(target.xo, target.yo, target.zo);
			hand = from.lerp(hand, 1.0 / (Timing.GRAB_REACH - state.age + 1));
		}

		target.setPos(hand.x, hand.y, hand.z);
		target.setDeltaMovement(Vec3.ZERO);
		state.flightYaw = holder.getYRot() + 180;
		faceBody(target, state.flightYaw);
	}

	private static void faceBody(AbstractClientPlayer player, float yaw) {
		player.yBodyRot = yaw;
		player.yBodyRotO = yaw;
	}

	static void clear() {
		STATES.clear();
	}
}
