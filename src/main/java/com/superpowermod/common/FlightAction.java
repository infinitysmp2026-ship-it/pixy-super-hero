package com.superpowermod.common;

/** Requests a client can make about a flight that is already running. The server checks every one. */
public enum FlightAction {
	/** The flyer pressed the carry key: pick somebody up, or put them down. */
	TOGGLE_CARRY,
	/** The flyer changed speed band. The value is a {@link FlightMode} ordinal. */
	MODE,
	/** The flyer touched down. The value is the downward speed on impact, in blocks per tick. */
	LANDED,
	/** The passenger wants to let go. */
	LEAVE;

	/** Returns null for an unknown id, so a bad packet is simply ignored. */
	public static FlightAction byId(int id) {
		FlightAction[] values = values();
		return id >= 0 && id < values.length ? values[id] : null;
	}
}
