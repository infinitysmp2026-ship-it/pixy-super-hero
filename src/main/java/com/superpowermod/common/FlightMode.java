package com.superpowermod.common;

/** How fast a flying hero is going. The flyer's own game decides it; the server tells everyone else. */
public enum FlightMode {
	HOVER,
	CRUISE,
	SONIC;

	public static FlightMode byId(int id) {
		FlightMode[] values = values();
		return id >= 0 && id < values.length ? values[id] : HOVER;
	}
}
