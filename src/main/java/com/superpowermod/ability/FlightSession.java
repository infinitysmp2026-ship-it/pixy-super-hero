package com.superpowermod.ability;

import com.superpowermod.ModSounds;
import com.superpowermod.common.Ability;
import com.superpowermod.common.CarryPath;
import com.superpowermod.common.Cue;
import com.superpowermod.common.FlightGuard;
import com.superpowermod.common.FlightMode;
import com.superpowermod.common.FlightSettings;
import com.superpowermod.common.GripPositions;
import com.superpowermod.common.ImpactKind;
import com.superpowermod.common.Timing;
import com.superpowermod.config.ModConfig;
import com.superpowermod.network.FlightStatePayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * One player's flight, from take-off to touchdown, including whoever they carry. The flyer's own game
 * moves them; the server decides when flight starts and ends, limits the speed, owns the passenger and
 * tells everyone else what they are seeing.
 */
final class FlightSession implements Session {
	/** Fewest ticks between two changes of speed band, so a client cannot flood everyone with them. */
	private static final int MODE_INTERVAL = 3;
	private static final int BOOM_INTERVAL = 40;
	private static final int CARRY_INTERVAL = 6;
	/** A passenger cannot let go in the instant they are picked up. */
	private static final int LEAVE_DELAY = 10;
	/** Ticks standing on the ground after which the server ends the flight itself. */
	private static final int IDLE_GROUND_TICKS = 40;
	private static final int DESCENT_GROUND_TICKS = 8;
	/** How far below the carry position a released passenger is set down on the ground. */
	private static final double DROP_REACH = 3.5;
	/** A carried player further than this from their place is pulled back by the server. */
	private static final double MIN_DRIFT = 24;

	private final UUID flyerId;
	private final ServerLevel level;
	private final ModConfig.Flight config;
	private final boolean fromGround;
	private final FlightGuard guard;

	private LivingEntity passenger;
	private FlightMode mode = FlightMode.HOVER;
	private FlightMode wantedMode = FlightMode.HOVER;
	private Cue flyerCue;
	private Cue passengerCue;
	private Vec3 lastPosition;
	private double carryBlend;
	private boolean descending;
	private boolean ended;
	private boolean stateChanged;
	private int age;
	private int groundTicks;
	private int modeChangedAt = -MODE_INTERVAL;
	private int boomAt = -BOOM_INTERVAL;
	private int carryChangedAt = -CARRY_INTERVAL;

	FlightSession(ServerPlayer flyer, ModConfig.Flight config) {
		this.flyerId = flyer.getUUID();
		this.level = (ServerLevel) flyer.level();
		this.config = config;
		this.fromGround = flyer.onGround();
		this.lastPosition = flyer.position();
		this.guard = new FlightGuard(speedLimit(), System.nanoTime());

		stopCreativeFlight(flyer);
		flyer.resetFallDistance();
		sendState(flyer);
		refreshCues(flyer);

		if (!fromGround) {
			Sync.sound(level, flyer.position(), ModSounds.FLIGHT_TAKEOFF, 1.0F);
		}
	}

	@Override
	public boolean involves(UUID entityId) {
		return !ended && (flyerId.equals(entityId) || (passenger != null && passenger.getUUID().equals(entityId)));
	}

	boolean isFlownBy(UUID playerId) {
		return !ended && flyerId.equals(playerId);
	}

	boolean isCarrying(UUID entityId) {
		return !ended && passenger != null && passenger.getUUID().equals(entityId);
	}

	@Override
	public boolean tick(MinecraftServer server) {
		if (ended) return false;

		ServerPlayer flyer = server.getPlayerList().getPlayer(flyerId);

		if (!Session.isUsable(flyer, level) || flyer.isPassenger() || flyer.isFallFlying() || flyer.isSleeping()
				|| flyer.isInWater() || flyer.isInLava()) {
			abort(flyer);
			return false;
		}

		age++;
		stopCreativeFlight(flyer);
		flyer.resetFallDistance();
		enforceSpeedLimit(flyer);

		if (fromGround && age == Timing.FLIGHT_WINDUP) {
			Sync.sound(level, flyer.position(), ModSounds.FLIGHT_TAKEOFF, 2.0F);
			Sync.impact(level, flyer.position(), ImpactKind.TAKEOFF, 4);
		}

		groundTicks = flyer.onGround() && !takingOff() ? groundTicks + 1 : 0;

		// normally the flyer's game reports the touchdown; this covers a report that never arrives
		if (groundTicks > (descending ? DESCENT_GROUND_TICKS : IDLE_GROUND_TICKS)) {
			land(flyer, 0);
			return false;
		}

		if (age - modeChangedAt >= MODE_INTERVAL && wantedMode != mode) {
			changeMode(flyer, wantedMode);
		}

		tickPassenger(server, flyer);

		if (stateChanged) {
			stateChanged = false;
			sendState(flyer);
		}

		refreshCues(flyer);
		return true;
	}

	// Requests

	/** The ability key during flight: start the automatic landing, or call it off. */
	void toggleDescent(ServerPlayer flyer) {
		if (ended || takingOff()) return;

		descending = !descending;
		mode = FlightMode.HOVER;
		wantedMode = FlightMode.HOVER;
		sendState(flyer);
		refreshCues(flyer);
	}

	void requestMode(FlightMode requested) {
		wantedMode = requested;
	}

	void requestLanding(ServerPlayer flyer, double impact) {
		if (ended || takingOff()) return;

		// only believe it if there really is ground underfoot
		boolean nearGround = flyer.onGround()
				|| !level.noCollision(flyer, flyer.getBoundingBox().move(new Vec3(0, -1.0, 0)));

		if (nearGround) {
			land(flyer, impact);
		}
	}

	void toggleCarry(ServerPlayer flyer) {
		if (ended || age - carryChangedAt < CARRY_INTERVAL) return;

		if (passenger != null) {
			releasePassenger();
			sendState(flyer);
			refreshCues(flyer);
			return;
		}

		if (!config.carryEnabled) {
			tell(flyer, "message.superpowermod.carry_disabled");
			return;
		}

		if (takingOff()) return;

		LivingEntity target = Targeting.findPassenger(flyer, config.carryRange, entity -> canCarry(flyer, entity));

		if (target == null) {
			tell(flyer, "message.superpowermod.no_passenger");
			return;
		}

		pickUp(target);
		sendState(flyer);
		refreshCues(flyer);
	}

	/** The passenger asks to let go. The flyer is told on the next tick. */
	void requestLeave() {
		if (!config.passengerCanLeave || age - carryChangedAt < LEAVE_DELAY) return;

		releasePassenger();
		stateChanged = true;
	}

	// Passenger

	private boolean canCarry(ServerPlayer flyer, LivingEntity entity) {
		if (entity == flyer || !entity.isAlive() || entity.isSpectator() || entity.isPassenger() || entity.isVehicle()
				|| entity.isSleeping() || entity.isFallFlying() || AbilityManager.isBusy(entity.getUUID())) {
			return false;
		}

		if (entity instanceof ServerPlayer ? !config.carryPlayers : !config.carryMobs) {
			return false;
		}

		return entity.getBbWidth() <= config.maxCarryWidth
				&& entity.getBbHeight() <= config.maxCarryHeight
				&& !config.excludedEntities.contains(
						BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
	}

	private void pickUp(LivingEntity target) {
		passenger = target;
		passengerCue = null;
		carryBlend = 0;
		carryChangedAt = age;
		target.setDeltaMovement(Vec3.ZERO);
		target.resetFallDistance();

		if (target instanceof ServerPlayer player) {
			stopCreativeFlight(player);
			Sync.velocity(player, Vec3.ZERO);
			tell(player, config.passengerCanLeave
					? "message.superpowermod.carried_can_leave"
					: "message.superpowermod.carried");
		} else if (target instanceof Mob mob) {
			mob.getNavigation().stop();
		}

		Sync.sound(level, target.position(), ModSounds.TITAN_GRAB, 0.8F);
	}

	private void tickPassenger(MinecraftServer server, ServerPlayer flyer) {
		if (passenger == null) return;

		// a player who relogged or respawned is a new object and no longer being carried
		boolean replaced = passenger instanceof ServerPlayer
				&& server.getPlayerList().getPlayer(passenger.getUUID()) != passenger;

		if (replaced || passenger.isRemoved() || !passenger.isAlive() || passenger.isSpectator()
				|| passenger.isPassenger() || passenger.level() != level) {
			releasePassenger();
			stateChanged = false;
			sendState(flyer);
			return;
		}

		passenger.resetFallDistance();
		carryBlend = CarryPath.blend(carryBlend, isFast());
		Vec3 place = GripPositions.resolve(level, passenger, flyer.position(), flyer.getYRot(),
				CarryPath.offset(carryBlend, flyer.getXRot()));

		if (passenger instanceof ServerPlayer player) {
			stopCreativeFlight(player);
			// their own game keeps them in place smoothly; step in only when it has clearly lost track
			double limit = Math.max(MIN_DRIFT, config.maxSpeed * 25);

			if (player.position().distanceToSqr(place) > limit * limit) {
				player.teleportTo(place.x, place.y, place.z);
			}
		} else {
			passenger.setPos(place.x, place.y, place.z);
			passenger.setDeltaMovement(Vec3.ZERO);
			passenger.setYRot(flyer.getYRot());
			passenger.setYHeadRot(flyer.getYRot());
			passenger.yBodyRot = flyer.getYRot();

			if (passenger instanceof Mob mob) {
				mob.getNavigation().stop();
			}
		}
	}

	/** Puts the passenger down safely: on the ground if it is close below, otherwise right where they are. */
	private void releasePassenger() {
		LivingEntity target = passenger;

		if (target == null) return;

		passenger = null;
		passengerCue = null;
		carryChangedAt = age;
		// their game must let go before the server moves them
		Sync.cue(target, Cue.STOP, null);

		// also covers a player who disconnected in mid-air and comes back later
		if (target instanceof ServerPlayer || (!target.isRemoved() && target.isAlive())) {
			FallProtection.protect(target);
		}

		if (target.isRemoved() || !target.isAlive() || target.level() != level) return;

		Vec3 spot = dropSpot(target);
		target.setDeltaMovement(Vec3.ZERO);

		if (target instanceof ServerPlayer player) {
			player.teleportTo(spot.x, spot.y, spot.z);
			Sync.velocity(player, Vec3.ZERO);
		} else {
			target.setPos(spot.x, spot.y, spot.z);
		}
	}

	private Vec3 dropSpot(LivingEntity target) {
		Vec3 from = target.position();
		AABB box = target.getBoundingBox().deflate(0.02, 0, 0.02);

		// stuck inside something, for example released against a wall: use the carrier's own spot
		if (!level.noCollision(target, box)) {
			return lastPosition;
		}

		for (double down = 0.25; down <= DROP_REACH; down += 0.25) {
			if (!level.noCollision(target, box.move(new Vec3(0, -down, 0)))) {
				return from.add(0, -(down - 0.25), 0);
			}
		}

		return from;
	}

	// Ending

	/** A proper touchdown. */
	private void land(ServerPlayer flyer, double impact) {
		releasePassenger();
		finish(flyer);
		Sync.cue(flyer, Cue.FLIGHT_LAND, null);
		boolean hard = impact > 1.2;
		Sync.sound(level, flyer.position(), ModSounds.FLIGHT_LAND, hard ? 2.0F : 1.0F);
		Sync.impact(level, flyer.position(), hard ? ImpactKind.HARD_LANDING : ImpactKind.TOUCHDOWN, hard ? 4 : 2);
	}

	/** Flight cut short: death, water, elytra, a dimension change, logging out and the like. */
	private void abort(ServerPlayer flyer) {
		releasePassenger();

		if (flyer == null) {
			ended = true;
			Sync.forget(flyerId);
			startCooldown();
			return;
		}

		finish(flyer);
		Sync.cue(flyer, Cue.STOP, null);
	}

	private void finish(ServerPlayer flyer) {
		ended = true;
		startCooldown();
		// covers the drop if the flight ended in mid-air
		FallProtection.protect(flyer);
		sendState(flyer);
	}

	private void startCooldown() {
		AbilityManager.startCooldown(flyerId, Ability.VILTRUMITE_FLIGHT, config.cooldownSeconds);
	}

	// Helpers

	private boolean takingOff() {
		return fromGround && age < Timing.FLIGHT_TAKEOFF;
	}

	private boolean isFast() {
		return !takingOff() && !descending && mode != FlightMode.HOVER;
	}

	/** The fastest any part of a flight moves: top speed, or the burst of a tall take-off. */
	private double speedLimit() {
		return Math.max(config.maxSpeed, 2.0);
	}

	private void enforceSpeedLimit(ServerPlayer flyer) {
		Vec3 position = flyer.position();
		FlightGuard.Result result = guard.record(position.distanceTo(lastPosition), speedLimit(), System.nanoTime());

		if (result == FlightGuard.Result.TOO_FAST) {
			flyer.teleportTo(lastPosition.x, lastPosition.y, lastPosition.z);
			tell(flyer, "message.superpowermod.too_fast");
		} else {
			lastPosition = position;
		}
	}

	private void changeMode(ServerPlayer flyer, FlightMode next) {
		mode = next;
		modeChangedAt = age;

		if (next == FlightMode.SONIC && !descending && !takingOff() && age - boomAt >= BOOM_INTERVAL) {
			boomAt = age;
			Vec3 center = flyer.position().add(0, 0.9, 0);
			Sync.sound(level, center, ModSounds.FLIGHT_BOOM, 3.0F);
			Sync.impact(level, center, ImpactKind.SONIC_BOOM, 3);
		}
	}

	/** Sends new animation states to everyone when something visible has changed. */
	private void refreshCues(ServerPlayer flyer) {
		Cue wanted;

		if (takingOff()) {
			wanted = Cue.FLIGHT_TAKEOFF;
		} else if (passenger != null) {
			wanted = isFast() ? Cue.FLIGHT_CARRY_FAST : Cue.FLIGHT_CARRY;
		} else if (descending) {
			wanted = Cue.FLIGHT_DESCEND;
		} else {
			wanted = switch (mode) {
				case HOVER -> Cue.FLIGHT_HOVER;
				case CRUISE -> Cue.FLIGHT_CRUISE;
				case SONIC -> Cue.FLIGHT_SONIC;
			};
		}

		if (wanted != flyerCue) {
			flyerCue = wanted;
			Sync.cue(flyer, wanted, null);
		}

		if (passenger != null) {
			Cue carried = isFast() ? Cue.FLIGHT_CARRIED_FAST : Cue.FLIGHT_CARRIED;

			if (carried != passengerCue) {
				passengerCue = carried;
				Sync.cue(passenger, carried, flyer);
			}
		}
	}

	private void sendState(ServerPlayer flyer) {
		if (!ServerPlayNetworking.canSend(flyer, FlightStatePayload.TYPE)) return;

		FlightSettings settings = new FlightSettings(config.hoverSpeed, config.verticalSpeed, config.maxSpeed,
				config.acceleration, config.deceleration, config.brake, config.takeoffHeight,
				config.carrySpeedMultiplier);
		ServerPlayNetworking.send(flyer, new FlightStatePayload(!ended, fromGround && age < Timing.FLIGHT_WINDUP,
				descending, passenger != null, settings));
	}

	private static void stopCreativeFlight(ServerPlayer player) {
		if (player.getAbilities().flying) {
			player.getAbilities().flying = false;
			player.onUpdateAbilities();
		}
	}

	private static void tell(ServerPlayer player, String key) {
		player.displayClientMessage(Component.translatable(key), true);
	}
}
