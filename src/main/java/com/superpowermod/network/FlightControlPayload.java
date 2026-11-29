package com.superpowermod.network;

import com.superpowermod.SuperpowerMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client to server: a request about a running flight. The server checks that it makes sense.
 *
 * @param action ordinal of {@link com.superpowermod.common.FlightAction}
 * @param value  extra number for some actions
 */
public record FlightControlPayload(int action, double value) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<FlightControlPayload> TYPE =
			new CustomPacketPayload.Type<>(SuperpowerMod.id("flight_control"));

	public static final StreamCodec<RegistryFriendlyByteBuf, FlightControlPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, FlightControlPayload::action,
			ByteBufCodecs.DOUBLE, FlightControlPayload::value,
			FlightControlPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
