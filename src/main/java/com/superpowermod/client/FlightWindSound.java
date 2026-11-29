package com.superpowermod.client;

import com.superpowermod.ModSounds;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

/** Rushing air that follows a flyer and grows louder and higher with speed. */
final class FlightWindSound extends AbstractTickableSoundInstance {
	private final Entity flyer;

	FlightWindSound(Entity flyer) {
		super(ModSounds.FLIGHT_WIND, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
		this.flyer = flyer;
		this.looping = true;
		this.delay = 0;
		this.volume = 0.01F;
		this.x = flyer.getX();
		this.y = flyer.getY();
		this.z = flyer.getZ();
	}

	@Override
	public boolean canStartSilent() {
		return true;
	}

	@Override
	public void tick() {
		boolean flying = !flyer.isRemoved() && ClientCues.cueOf(flyer.getId()).isFlying();
		double dx = flyer.getX() - flyer.xo;
		double dy = flyer.getY() - flyer.yo;
		double dz = flyer.getZ() - flyer.zo;
		double speed = Math.sqrt(dx * dx + dy * dy + dz * dz);
		// quiet when hovering, full roar near top speed
		float wanted = flying ? (float) Math.max(0.04, Math.min(1, (speed - 0.15) / 1.8)) : 0;

		this.volume += (wanted - this.volume) * 0.15F;
		this.pitch = 0.8F + 0.55F * (float) Math.min(1, speed / 2.2);
		this.x = flyer.getX();
		this.y = flyer.getY();
		this.z = flyer.getZ();

		if (!flying && this.volume < 0.02F) {
			stop();
		}
	}
}
