package com.superpowermod.network;

import com.superpowermod.SuperpowerMod;
import com.superpowermod.common.FlightSettings;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server to the flying player only: whether their game should be flying them, and how.
 *
 * @param active     false once the flight is over
 * @param takingOff  the flight is starting from the ground
 * @param descending the automatic landing is on
 * @param carrying   somebody is being carried, which slows the flyer
 * @param settings   speeds and rates from the server config
 */
public record FlightStatePayload(boolean active, boolean takingOff, boolean descending, boolean carrying,
		FlightSettings settings) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<FlightStatePayload> TYPE =
			new CustomPacketPayload.Type<>(SuperpowerMod.id("flight_state"));

	public static final StreamCodec<RegistryFriendlyByteBuf, FlightStatePayload> CODEC = StreamCodec.of(
			(buffer, payload) -> {
				buffer.writeBoolean(payload.active);
				buffer.writeBoolean(payload.takingOff);
				buffer.writeBoolean(payload.descending);
				buffer.writeBoolean(payload.carrying);
				FlightSettings settings = payload.settings;
				buffer.writeDouble(settings.hoverSpeed());
				buffer.writeDouble(settings.verticalSpeed());
				buffer.writeDouble(settings.maxSpeed());
				buffer.writeDouble(settings.acceleration());
				buffer.writeDouble(settings.deceleration());
				buffer.writeDouble(settings.brake());
				buffer.writeDouble(settings.takeoffHeight());
				buffer.writeDouble(settings.carrySpeedMultiplier());
			},
			// arguments are read left to right, in the order they were written
			buffer -> new FlightStatePayload(buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
					buffer.readBoolean(), new FlightSettings(buffer.readDouble(), buffer.readDouble(),
							buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
							buffer.readDouble(), buffer.readDouble())));

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
