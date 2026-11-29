package com.superpowermod.client;

import com.superpowermod.common.Cue;
import com.superpowermod.common.FlightAction;
import com.superpowermod.common.FlightMode;
import com.superpowermod.common.FlightPhysics;
import com.superpowermod.common.FlightSettings;
import com.superpowermod.common.Timing;
import com.superpowermod.network.FlightControlPayload;
import com.superpowermod.network.FlightStatePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Flies the local player. Like all player movement in Minecraft this runs in the player's own game;
 * the server decides when it starts and ends and limits the speed.
 */
public final class ClientFlight {
	/** A longer step than this in one tick was a teleport, so momentum is dropped. */
	private static final double TELEPORT = 8;
	private static final int REPORT_INTERVAL = 3;
	private static final int LANDING_RETRY = 10;
	/** Downward speed that counts as flying into the ground on purpose. */
	private static final double LANDING_SPEED = 0.35;
	private static final double HEIGHT_PROBE = 12;

	private static final FlightPhysics.Motion MOTION = new FlightPhysics.Motion();

	/** The server's latest word on this flight, or null while not flying. */
	private static FlightStatePayload state;
	/** The player object being flown; it is replaced on respawn and on a change of world. */
	private static LocalPlayer flown;
	private static Vec3 lastPosition;
	private static FlightMode reported = FlightMode.HOVER;
	private static int takeoffAge = -1;
	private static int reportWait;
	private static int landingWait;
	private static boolean sneakWasDown;

	private static float fovBoost;

	private ClientFlight() {
	}

	static void receive(Minecraft client, FlightStatePayload payload) {
		if (!payload.active()) {
			if (state != null && client.player != null) {
				// keep only a little momentum, so an interrupted flight drops instead of shooting on
				Vec3 velocity = client.player.getDeltaMovement();
				client.player.setDeltaMovement(velocity.x * 0.2, Math.min(0, velocity.y * 0.2), velocity.z * 0.2);
			}

			stop();
			return;
		}

		if (client.player == null) return;

		if (state == null || flown != client.player) {
			stop();
			flown = client.player;
			Vec3 velocity = flown.getDeltaMovement();
			// starting in mid-air catches the fall instead of stopping dead
			MOTION.x = velocity.x * 0.5;
			MOTION.y = payload.takingOff() ? 0 : velocity.y * 0.5;
			MOTION.z = velocity.z * 0.5;
			takeoffAge = payload.takingOff() ? 0 : -1;
			sneakWasDown = client.options.keyShift.isDown();
		}

		state = payload;
	}

	/** Runs before the player moves. */
	static void startTick(Minecraft client) {
		LocalPlayer player = client.player;

		if (player == null || client.isPaused()) return;

		Cue cue = ClientCues.cueOf(player.getId());

		if (cue.isCarried()) {
			// read before the movement keys are released for the carried player
			if (client.options.keyShift.isDown()) {
				send(FlightAction.LEAVE, 0);
			}

			player.setDeltaMovement(Vec3.ZERO);
			return;
		}

		if (state == null) return;

		if (player != flown) {
			stop();
			return;
		}

		// a double jump must not switch creative flight on underneath this one
		player.getAbilities().flying = false;
		FlightSettings settings = state.settings();
		Options options = client.options;
		boolean sneak = options.keyShift.isDown();
		double commandedFall = Math.max(0, -MOTION.y);
		reconcile(player.position());

		FlightPhysics.Input input = new FlightPhysics.Input(
				axis(options.keyUp.isDown(), options.keyDown.isDown()),
				axis(options.keyLeft.isDown(), options.keyRight.isDown()),
				options.keyJump.isDown(),
				sneak,
				options.keySprint.isDown(),
				sneak && !sneakWasDown,
				player.getYRot(),
				player.getXRot());
		sneakWasDown = sneak;

		if (takeoffAge >= 0) {
			takeoff(settings);
		} else if (state.descending()) {
			FlightPhysics.descend(MOTION, input, settings, heightAboveGround(player));
		} else {
			FlightPhysics.step(MOTION, input, settings, state.carrying());
		}

		if (landingWait > 0) landingWait--;

		boolean meantToLand = state.descending() || commandedFall > LANDING_SPEED
				|| (input.down() && !input.sprint() && MOTION.lockedSpeed == 0);

		if (takeoffAge < 0 && player.onGround() && meantToLand && landingWait == 0) {
			landingWait = LANDING_RETRY;
			send(FlightAction.LANDED, commandedFall);
		}

		report(input, settings);
		player.setDeltaMovement(MOTION.x, MOTION.y, MOTION.z);
		lastPosition = player.position();
	}

	private static void takeoff(FlightSettings settings) {
		if (takeoffAge < Timing.FLIGHT_WINDUP) {
			MOTION.stop();
		} else if (takeoffAge == Timing.FLIGHT_WINDUP) {
			MOTION.y = FlightPhysics.takeoffSpeed(settings.takeoffHeight());
		} else {
			MOTION.y *= FlightPhysics.TAKEOFF_DRAG;
		}

		if (++takeoffAge >= Timing.FLIGHT_TAKEOFF) {
			takeoffAge = -1;
		}
	}

	/** Takes the momentum away in any direction where walls, ground or ceiling stopped the last move. */
	private static void reconcile(Vec3 position) {
		if (lastPosition == null) return;

		Vec3 moved = position.subtract(lastPosition);

		if (moved.lengthSqr() > TELEPORT * TELEPORT) {
			MOTION.stop();
			return;
		}

		MOTION.x = blocked(MOTION.x, moved.x);
		MOTION.y = blocked(MOTION.y, moved.y);
		MOTION.z = blocked(MOTION.z, moved.z);
	}

	private static double blocked(double wanted, double moved) {
		return Math.abs(wanted) > 0.05 && Math.abs(moved) < Math.abs(wanted) * 0.5 ? moved : wanted;
	}

	private static void report(FlightPhysics.Input input, FlightSettings settings) {
		if (reportWait > 0) reportWait--;

		if (takeoffAge >= 0 || state.descending()) {
			// the server starts again from hovering after either of these
			reported = FlightMode.HOVER;
			return;
		}

		FlightMode mode = FlightPhysics.mode(reported, MOTION.speed(), input.sprint(), settings, state.carrying());

		if (mode != reported && reportWait == 0) {
			reported = mode;
			reportWait = REPORT_INTERVAL;
			send(FlightAction.MODE, mode.ordinal());
		}
	}

	private static double heightAboveGround(LocalPlayer player) {
		for (double height = 0.25; height <= HEIGHT_PROBE; height += 0.25) {
			if (!player.level().noCollision(player, player.getBoundingBox().move(new Vec3(0, -height, 0)))) {
				return height - 0.25;
			}
		}

		return HEIGHT_PROBE;
	}

	/** The carry key. Only a flyer's press means anything to the server. */
	static void toggleCarry() {
		if (state != null) {
			send(FlightAction.TOGGLE_CARRY, 0);
		}
	}

	/** Runs after movement: field of view and rumble that grow with speed. */
	static void endTick(Minecraft client) {
		LocalPlayer player = client.player;

		if (player == null) return;

		if (state != null) {
			player.getAbilities().flying = false;
		}

		Cue cue = ClientCues.cueOf(player.getId());
		double speed = player.position().distanceTo(new Vec3(player.xo, player.yo, player.zo));
		double top = state != null ? state.settings().maxSpeed() : 2.2;
		double slow = state != null ? state.settings().hoverSpeed() : 0.35;
		// anything faster than this is a teleport, which should not shake the camera
		boolean fast = (cue.isFlying() || cue.isCarried()) && speed < TELEPORT;
		float ratio = fast ? (float) Math.max(0, Math.min(1, (speed - slow) / Math.max(0.1, top - slow))) : 0;

		fovBoost += (ratio - fovBoost) * 0.25F;

		if (ratio > 0.65F) {
			CameraShake.rumble((ratio - 0.65F) / 0.35F * (cue.isCarried() ? 0.3F : 0.45F));
		}
	}

	/** Extra field of view as a fraction, 0 when standing still. Read by the field of view mixin. */
	public static float fovBoost() {
		if (!ClientConfig.get().flightFovEffect) return 0;

		return fovBoost * 0.22F * (float) ClientConfig.get().flightFovStrength;
	}

	private static int axis(boolean positive, boolean negative) {
		return (positive ? 1 : 0) - (negative ? 1 : 0);
	}

	private static void send(FlightAction action, double value) {
		if (ClientPlayNetworking.canSend(FlightControlPayload.TYPE)) {
			ClientPlayNetworking.send(new FlightControlPayload(action.ordinal(), value));
		}
	}

	private static void stop() {
		state = null;
		flown = null;
		lastPosition = null;
		reported = FlightMode.HOVER;
		takeoffAge = -1;
		reportWait = 0;
		landingWait = 0;
		MOTION.stop();
	}

	static void clear() {
		stop();
		fovBoost = 0;
	}
}
