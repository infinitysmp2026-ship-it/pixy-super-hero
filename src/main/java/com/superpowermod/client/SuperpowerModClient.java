package com.superpowermod.client;

import com.superpowermod.common.Ability;
import com.superpowermod.common.Cue;
import com.superpowermod.network.ActivatePayload;
import com.superpowermod.network.CuePayload;
import com.superpowermod.network.FlightStatePayload;
import com.superpowermod.network.ImpactPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.entity.event.v1.EntityElytraEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

public final class SuperpowerModClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientConfig.load();
		ModKeys.register();
		ClientAnimations.register();

		ClientPlayNetworking.registerGlobalReceiver(CuePayload.TYPE,
				(payload, context) -> ClientCues.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(ImpactPayload.TYPE,
				(payload, context) -> ClientEffects.receive(context.client(), payload));
		ClientPlayNetworking.registerGlobalReceiver(FlightStatePayload.TYPE,
				(payload, context) -> ClientFlight.receive(context.client(), payload));

		// a flyer's double jump must not try to open an elytra on this side either
		EntityElytraEvents.ALLOW.register(entity -> {
			Cue cue = entity instanceof LocalPlayer ? ClientCues.cueOf(entity.getId()) : Cue.STOP;
			return !cue.isFlying() && !cue.isCarried();
		});

		// flight first: it reads the sneak key before a carried player's keys are released
		ClientTickEvents.START_CLIENT_TICK.register(ClientFlight::startTick);
		ClientTickEvents.START_CLIENT_TICK.register(ClientCues::startTick);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			handleKeys(client);

			if (client.level != null && !client.isPaused()) {
				ClientCues.endTick(client);
				ClientEffects.tick(client);
				CameraShake.tick();
				// after the shake has faded a step, so this tick's rumble is drawn at full strength
				ClientFlight.endTick(client);
				FlightSounds.tick();
			}
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ClientCues.clear();
			ClientEffects.clear();
			CameraShake.clear();
			ClientFlight.clear();
			FlightSounds.clear();
		});
	}

	private static void handleKeys(Minecraft client) {
		while (ModKeys.skySlam().consumeClick()) {
			activate(client, Ability.SKY_SLAM);
		}

		while (ModKeys.titanThrow().consumeClick()) {
			activate(client, Ability.TITAN_THROW);
		}

		while (ModKeys.flight().consumeClick()) {
			activate(client, Ability.VILTRUMITE_FLIGHT);
		}

		while (ModKeys.carry().consumeClick()) {
			ClientFlight.toggleCarry();
		}
	}

	private static void activate(Minecraft client, Ability ability) {
		if (client.player != null && ClientPlayNetworking.canSend(ActivatePayload.TYPE)) {
			ClientPlayNetworking.send(new ActivatePayload(ability.ordinal()));
		}
	}
}
