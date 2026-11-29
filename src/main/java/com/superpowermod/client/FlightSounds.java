package com.superpowermod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import java.util.HashMap;
import java.util.Map;

/** Keeps exactly one wind loop running for every flyer in view. */
final class FlightSounds {
	private static final Map<Integer, FlightWindSound> LOOPS = new HashMap<>();

	private FlightSounds() {
	}

	static void keepPlaying(Minecraft client, Entity flyer) {
		FlightWindSound loop = LOOPS.get(flyer.getId());

		if (loop == null || loop.isStopped()) {
			loop = new FlightWindSound(flyer);
			LOOPS.put(flyer.getId(), loop);
			client.getSoundManager().play(loop);
		}
	}

	static void tick() {
		LOOPS.values().removeIf(FlightWindSound::isStopped);
	}

	static void clear() {
		// leaving a world stops all sounds by itself
		LOOPS.clear();
	}
}
