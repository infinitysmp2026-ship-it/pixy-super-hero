package com.superpowermod.ability;

import com.superpowermod.common.Ability;
import com.superpowermod.common.FlightAction;
import com.superpowermod.common.FlightMode;
import com.superpowermod.config.ConfigManager;
import com.superpowermod.config.ModConfig;
import net.fabricmc.fabric.api.entity.event.v1.EntityElytraEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Validates activations, runs the active abilities and keeps cooldowns. Server thread only. */
public final class AbilityManager {
	private static final List<Session> SESSIONS = new ArrayList<>();
	private static final List<Session> PENDING = new ArrayList<>();
	private static final List<ShockwaveEffect> SHOCKWAVES = new ArrayList<>();
	/** Server tick on which each ability becomes ready again. */
	private static final Map<UUID, EnumMap<Ability, Long>> COOLDOWNS = new HashMap<>();

	private static long ticks;

	private AbilityManager() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(AbilityManager::tick);

		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
				!(source.is(DamageTypeTags.IS_FALL)
						&& (FallProtection.isProtected(entity.getUUID()) || isAirborneByAbility(entity.getUUID()))));

		// A flyer's double jump must not open an elytra. Only the server's own players are looked up here.
		EntityElytraEvents.ALLOW.register(entity ->
				!(entity instanceof ServerPlayer && isAirborneByAbility(entity.getUUID())));

		// Someone who walks into view part way through an ability still sees the right animation.
		EntityTrackingEvents.START_TRACKING.register((tracked, viewer) -> {
			Sync.resend(tracked, viewer, ticks);
		});

		ServerLifecycleEvents.SERVER_STOPPED.register(server -> reset());
	}

	public static void tryActivate(ServerPlayer player, Ability ability) {
		FlightSession flight = flightOf(player.getUUID());

		if (flight != null) {
			// the flight key lands; the other abilities have to wait until the hero is down
			if (ability == Ability.VILTRUMITE_FLIGHT) {
				flight.toggleDescent(player);
			} else {
				tell(player, Component.translatable("message.superpowermod.flying"));
			}

			return;
		}

		if (!player.isAlive() || player.isSpectator() || player.isPassenger() || player.isFallFlying()
				|| isBusy(player.getUUID())) {
			tell(player, Component.translatable("message.superpowermod.busy"));
			return;
		}

		ConfigManager.reloadIfChanged();
		ModConfig config = ConfigManager.get();

		long readyAt = COOLDOWNS.getOrDefault(player.getUUID(), new EnumMap<>(Ability.class))
				.getOrDefault(ability, 0L);

		if (ticks < readyAt) {
			long seconds = (readyAt - ticks + 19) / 20;
			tell(player, Component.translatable("message.superpowermod.cooldown",
					Component.translatable(ability.translationKey()), seconds));
			return;
		}

		double cooldownSeconds;

		switch (ability) {
			case SKY_SLAM -> {
				if (player.isInWater() || player.isInLava()) {
					tell(player, Component.translatable("message.superpowermod.not_here"));
					return;
				}

				SESSIONS.add(new SkySlamSession(player, config.skySlam, ticks));
				cooldownSeconds = config.skySlam.cooldownSeconds;
			}
			case TITAN_THROW -> {
				ServerPlayer target = Targeting.findPlayer(player, config.titanThrow.grabRange);

				if (target == null) {
					tell(player, Component.translatable("message.superpowermod.no_target"));
					return;
				}

				if (target.isFallFlying() || isBusy(target.getUUID())) {
					tell(player, Component.translatable("message.superpowermod.target_busy"));
					return;
				}

				SESSIONS.add(new TitanThrowSession(player, target, config.titanThrow, ticks));
				cooldownSeconds = config.titanThrow.cooldownSeconds;
			}
			case VILTRUMITE_FLIGHT -> {
				if (!config.flight.enabled) {
					tell(player, Component.translatable("message.superpowermod.flight_disabled"));
					return;
				}

				if (player.isInWater() || player.isInLava() || player.isSleeping()) {
					tell(player, Component.translatable("message.superpowermod.flight_not_here"));
					return;
				}

				if (!player.onGround() && !config.flight.allowMidAirStart) {
					tell(player, Component.translatable("message.superpowermod.flight_ground_only"));
					return;
				}

				SESSIONS.add(new FlightSession(player, config.flight));
				// the cooldown starts when the flight ends
				return;
			}
			default -> throw new IllegalStateException("Unknown ability " + ability);
		}

		startCooldown(player.getUUID(), ability, cooldownSeconds);
	}

	/** A request about a running flight, from the flyer or from the player being carried. */
	public static void flightControl(ServerPlayer player, FlightAction action, double value) {
		if (action == FlightAction.LEAVE) {
			for (Session session : SESSIONS) {
				if (session instanceof FlightSession flight && flight.isCarrying(player.getUUID())) {
					flight.requestLeave();
					return;
				}
			}

			return;
		}

		FlightSession flight = flightOf(player.getUUID());

		if (flight == null) return;

		switch (action) {
			case TOGGLE_CARRY -> flight.toggleCarry(player);
			case MODE -> flight.requestMode(FlightMode.byId((int) value));
			case LANDED -> flight.requestLanding(player, value);
			case LEAVE -> {
			}
		}
	}

	/** True while the mod itself is holding this player or creature in the air by flying. */
	public static boolean isAirborneByAbility(UUID entityId) {
		for (Session session : SESSIONS) {
			if (session instanceof FlightSession flight && flight.involves(entityId)) return true;
		}

		return false;
	}

	static void startCooldown(UUID playerId, Ability ability, double seconds) {
		COOLDOWNS.computeIfAbsent(playerId, id -> new EnumMap<>(Ability.class))
				.put(ability, ticks + Math.round(seconds * 20));
	}

	private static FlightSession flightOf(UUID playerId) {
		for (Session session : SESSIONS) {
			if (session instanceof FlightSession flight && flight.isFlownBy(playerId)) return flight;
		}

		return null;
	}

	private static void tick(MinecraftServer server) {
		ticks++;

		// Sessions may start follow-up sessions while ticking; those are queued in PENDING.
		SESSIONS.removeIf(session -> !session.tick(server));
		SESSIONS.addAll(PENDING);
		PENDING.clear();

		SHOCKWAVES.removeIf(wave -> !wave.tick(server));
		FallProtection.tick(server);
		Sync.tick(ticks);
	}

	static void startFollowUp(Session session) {
		PENDING.add(session);
	}

	static void addShockwave(ShockwaveEffect wave) {
		SHOCKWAVES.add(wave);
	}

	static boolean isBusy(UUID playerId) {
		for (Session session : SESSIONS) {
			if (session.involves(playerId)) return true;
		}

		for (Session session : PENDING) {
			if (session.involves(playerId)) return true;
		}

		return false;
	}

	static long currentTick() {
		return ticks;
	}

	private static void tell(ServerPlayer player, Component message) {
		player.displayClientMessage(message, true);
	}

	private static void reset() {
		SESSIONS.clear();
		PENDING.clear();
		SHOCKWAVES.clear();
		COOLDOWNS.clear();
		FallProtection.clear();
		Sync.clear();
		ticks = 0;
	}
}
