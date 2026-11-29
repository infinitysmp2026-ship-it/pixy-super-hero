package com.superpowermod.common;

/**
 * The server's speed limit for flyers. It is a budget of distance that refills with real time, so a
 * burst of delayed movement packets after a lag spike is accepted, while flying faster than allowed
 * for any length of time is not.
 */
public final class FlightGuard {
	public enum Result {
		OK,
		/** A jump far too big to be flight, such as a command or ender pearl. Accepted. */
		TELEPORTED,
		TOO_FAST
	}

	/** A single tick longer than this can only be a teleport; vanilla rejects such client moves. */
	private static final double TELEPORT = 60;
	private static final double TOLERANCE = 1.4;
	private static final double SLACK = 10;
	/** Seconds of delayed movement that may arrive at once. */
	private static final double BURST_SECONDS = 1.5;

	private double budget;
	private long last;

	public FlightGuard(double limitPerTick, long nowNanos) {
		this.budget = capacity(limitPerTick);
		this.last = nowNanos;
	}

	/**
	 * @param distance     blocks moved since the previous call
	 * @param limitPerTick fastest legitimate speed in blocks per tick
	 */
	public Result record(double distance, double limitPerTick, long nowNanos) {
		double seconds = Math.max(0, (nowNanos - last) / 1.0e9);
		last = nowNanos;

		if (distance > TELEPORT) {
			budget = capacity(limitPerTick);
			return Result.TELEPORTED;
		}

		budget = Math.min(capacity(limitPerTick), budget + limitPerTick * 20 * TOLERANCE * seconds);
		budget -= distance;

		if (budget < 0) {
			// the move is refused, so it costs nothing; handing out a fresh budget here would let a cheat carry on
			budget += distance;
			return Result.TOO_FAST;
		}

		return Result.OK;
	}

	private static double capacity(double limitPerTick) {
		return limitPerTick * 20 * BURST_SECONDS + SLACK;
	}
}
