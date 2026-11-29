package com.superpowermod.common;

/**
 * The movement numbers of one flight, taken from the server config and sent to the flyer. All speeds
 * are in blocks per tick and all rates are speed change per tick.
 */
public record FlightSettings(double hoverSpeed, double verticalSpeed, double maxSpeed, double acceleration,
		double deceleration, double brake, double takeoffHeight, double carrySpeedMultiplier) {
}
