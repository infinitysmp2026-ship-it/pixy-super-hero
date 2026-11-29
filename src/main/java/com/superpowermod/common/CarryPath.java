package com.superpowermod.common;

/** Where a passenger rides, relative to the carrier's feet. Shared by the server and every client. */
public final class CarryPath {
	/** Blocks in front of the carrier while hovering. */
	private static final double HOVER_FORWARD = 0.6;
	private static final double HOVER_UP = 0.15;
	/** Blocks beneath the carrier's body while stretched out at speed. */
	private static final double FAST_BENEATH = 0.65;
	private static final double FAST_FORWARD = 0.2;
	/** Change of the blend value per tick, from hanging in front to lying underneath. */
	private static final double BLEND_STEP = 0.125;

	private CarryPath() {
	}

	/** Moves a 0..1 blend value one tick towards the pose for the current speed. */
	public static double blend(double current, boolean fast) {
		return fast ? Math.min(1, current + BLEND_STEP) : Math.max(0, current - BLEND_STEP);
	}

	/**
	 * @param fast  0 hanging in front, 1 slung underneath
	 * @param pitch carrier's camera pitch in degrees, positive looking down
	 */
	public static GripPath.Offset offset(double fast, float pitch) {
		double smooth = fast * fast * (3 - 2 * fast);
		double angle = Math.toRadians(pitch);
		// "underneath" turns with the carrier's body when they climb or dive
		double fastForward = FAST_FORWARD - FAST_BENEATH * Math.sin(angle);
		double fastUp = -FAST_BENEATH * Math.cos(angle);

		return new GripPath.Offset(
				HOVER_FORWARD + (fastForward - HOVER_FORWARD) * smooth,
				0,
				HOVER_UP + (fastUp - HOVER_UP) * smooth);
	}
}
