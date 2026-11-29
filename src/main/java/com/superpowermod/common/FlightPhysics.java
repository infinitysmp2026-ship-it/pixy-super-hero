package com.superpowermod.common;

/**
 * The movement model of Viltrumite Flight. It is plain maths with no game classes, so it can be tested
 * on its own. The flying player's client runs it once per tick.
 */
public final class FlightPhysics {
	/** Share of the remaining way the flight direction turns towards the camera each tick. */
	private static final double TURN_RATE = 0.28;
	/** Below this speed there is no momentum worth steering, so fast flight starts along the camera. */
	private static final double STEER_SPEED = 0.15;
	/** Hovering reacts faster than high speed flight, so small corrections feel direct. */
	private static final double HOVER_RESPONSE = 1.6;
	/** Share of the take-off speed that is left after each tick. */
	public static final double TAKEOFF_DRAG = 0.86;
	/** Fraction of top speed at which high-speed flight begins, and ends again. */
	public static final double SONIC_ENTER = 0.8;
	public static final double SONIC_LEAVE = 0.72;

	/**
	 * The keys and camera of one tick.
	 *
	 * @param forward 1 forwards, -1 backwards
	 * @param left    1 to the left, -1 to the right
	 * @param lock    true only on the tick the speed lock was pressed
	 * @param yaw     camera yaw in degrees, 0 facing south (+z)
	 * @param pitch   camera pitch in degrees, positive looking down
	 */
	public record Input(int forward, int left, boolean up, boolean down, boolean sprint, boolean lock,
			float yaw, float pitch) {
	}

	/** Momentum carried from one tick to the next. */
	public static final class Motion {
		public double x;
		public double y;
		public double z;
		/** Speed being held without the sprint key, or 0. */
		public double lockedSpeed;

		public double speed() {
			return Math.sqrt(x * x + y * y + z * z);
		}

		public void stop() {
			x = 0;
			y = 0;
			z = 0;
			lockedSpeed = 0;
		}
	}

	private FlightPhysics() {
	}

	/** One tick of ordinary flight: hovering, or fast flight along the camera. */
	public static void step(Motion motion, Input input, FlightSettings settings, boolean carrying) {
		double load = carrying ? settings.carrySpeedMultiplier() : 1;
		double speed = motion.speed();

		if (input.forward() < 0) {
			motion.lockedSpeed = 0;
		} else if (input.lock()) {
			// pressing again releases the lock; it can only be set while actually flying fast
			if (motion.lockedSpeed > 0) {
				motion.lockedSpeed = 0;
			} else if (input.sprint() && speed > settings.hoverSpeed() * load) {
				motion.lockedSpeed = speed;
			}
		}

		boolean fast = motion.lockedSpeed > 0 || (input.sprint() && input.forward() >= 0);

		if (fast) {
			double target = motion.lockedSpeed > 0
					? Math.min(motion.lockedSpeed, settings.maxSpeed() * load)
					: settings.maxSpeed() * load;
			fly(motion, input, settings, target);
		} else {
			hover(motion, input, settings, load);
		}
	}

	private static void fly(Motion motion, Input input, FlightSettings settings, double target) {
		double yaw = Math.toRadians(input.yaw());
		double pitch = Math.toRadians(input.pitch());
		double lookX = -Math.sin(yaw) * Math.cos(pitch);
		double lookY = -Math.sin(pitch);
		double lookZ = Math.cos(yaw) * Math.cos(pitch);

		double speed = motion.speed();
		double dirX = lookX;
		double dirY = lookY;
		double dirZ = lookZ;

		if (speed > STEER_SPEED) {
			dirX = motion.x / speed + (lookX - motion.x / speed) * TURN_RATE;
			dirY = motion.y / speed + (lookY - motion.y / speed) * TURN_RATE;
			dirZ = motion.z / speed + (lookZ - motion.z / speed) * TURN_RATE;
			double length = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);

			// looking exactly backwards leaves no direction to blend towards
			if (length < 0.05) {
				dirX = lookX;
				dirY = lookY;
				dirZ = lookZ;
			} else {
				dirX /= length;
				dirY /= length;
				dirZ /= length;
			}
		}

		double next = approach(speed, target, speed < target ? settings.acceleration() : settings.deceleration());
		motion.x = dirX * next;
		motion.y = dirY * next;
		motion.z = dirZ * next;
	}

	private static void hover(Motion motion, Input input, FlightSettings settings, double load) {
		double yaw = Math.toRadians(input.yaw());
		double forward = input.forward();
		double left = input.left();
		double length = Math.sqrt(forward * forward + left * left);

		if (length > 1) {
			forward /= length;
			left /= length;
		}

		double horizontal = settings.hoverSpeed() * load;
		// facing south (yaw 0), forwards is +z and left is +x
		double targetX = (-Math.sin(yaw) * forward + Math.cos(yaw) * left) * horizontal;
		double targetZ = (Math.cos(yaw) * forward + Math.sin(yaw) * left) * horizontal;
		double targetY = ((input.up() ? 1 : 0) - (input.down() ? 1 : 0)) * settings.verticalSpeed() * load;

		double rate;

		if (motion.speed() > Math.max(horizontal, settings.verticalSpeed()) * 1.25) {
			// coming out of fast flight: glide down in speed, or brake hard with the back key
			rate = input.forward() < 0 ? settings.brake() : settings.deceleration();
		} else {
			rate = settings.acceleration() * HOVER_RESPONSE;
		}

		towards(motion, targetX, targetY, targetZ, rate);
	}

	/**
	 * One tick of the automatic landing: sideways speed bleeds away and the hero sinks, slower the
	 * closer the ground is.
	 *
	 * @param height blocks between the hero's feet and the ground below
	 */
	public static void descend(Motion motion, Input input, FlightSettings settings, double height) {
		motion.lockedSpeed = 0;
		double vertical = motion.y;
		hover(motion, new Input(input.forward(), input.left(), false, false, false, false, input.yaw(), 0),
				settings, 1);
		double wanted = -sinkSpeed(height);
		motion.y = approach(vertical, wanted, Math.max(settings.deceleration(), 0.1));
	}

	/** Downward speed of the automatic landing at a given height above the ground. */
	public static double sinkSpeed(double height) {
		return Math.max(0.12, Math.min(0.9, height * 0.12));
	}

	/** Upward speed on the first tick of the take-off burst, so the burst rises the given height. */
	public static double takeoffSpeed(double height) {
		int ticks = Timing.FLIGHT_TAKEOFF - Timing.FLIGHT_WINDUP;
		return height * (1 - TAKEOFF_DRAG) / (1 - Math.pow(TAKEOFF_DRAG, ticks));
	}

	/** Which speed band the hero is in, with a margin so it does not flicker at the boundary. */
	public static FlightMode mode(FlightMode previous, double speed, boolean sprinting, FlightSettings settings,
			boolean carrying) {
		double load = carrying ? settings.carrySpeedMultiplier() : 1;
		double top = settings.maxSpeed() * load;
		double slow = settings.hoverSpeed() * load;
		// with an unusually low top speed, hovering must not count as high speed
		double sonic = Math.max(top * SONIC_ENTER, slow * 2);
		double sonicEnd = sonic * SONIC_LEAVE / SONIC_ENTER;

		if (speed >= sonic || (previous == FlightMode.SONIC && speed >= sonicEnd)) {
			return FlightMode.SONIC;
		}

		if (speed > slow * 1.5 || (sprinting && speed > slow * 0.6)
				|| (previous == FlightMode.CRUISE && speed > slow * 1.15)) {
			return FlightMode.CRUISE;
		}

		return FlightMode.HOVER;
	}

	private static void towards(Motion motion, double x, double y, double z, double rate) {
		double dx = x - motion.x;
		double dy = y - motion.y;
		double dz = z - motion.z;
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);

		if (distance <= rate) {
			motion.x = x;
			motion.y = y;
			motion.z = z;
		} else {
			motion.x += dx / distance * rate;
			motion.y += dy / distance * rate;
			motion.z += dz / distance * rate;
		}
	}

	private static double approach(double value, double target, double rate) {
		return value < target ? Math.min(target, value + rate) : Math.max(target, value - rate);
	}
}
