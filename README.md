# Superpower Mod

Three cinematic abilities for **Minecraft Java Edition 1.21.11 (Fabric)**: **Sky Slam**, **Titan Throw** (grab and
throw) and **Viltrumite Flight**.

> **Status of version 1.1.0: flight has not been compiled against Minecraft or tested in game yet.**
> Version 1.0.0 (Sky Slam and Titan Throw) built successfully on GitHub Actions. The new flight code was written
> where Minecraft and Fabric cannot be downloaded, so its first real compile is your next build. If it fails, copy
> the whole error output and send it back. See [What has been checked](#what-has-been-checked).

## The abilities

| Key | Ability | What happens |
|-----|---------|--------------|
| **R** | Sky Slam | Crouch, launch about 22 blocks, front flip, dive, three-point landing. A shockwave ring spreads out, nearby players are launched away and a shallow crater breaks open. |
| **G** | Titan Throw | Aim at a player within 4.5 blocks. You grab and lift them, swing them over your shoulder and throw them about 30 blocks on level ground. They tumble through the air, crash on their back and get up. |
| **V** | Viltrumite Flight | Take off, hover and fly, up to 44 blocks per second. Press V again to land. See [Flight](#flight). |
| **H** | Pick up / release | While flying, pick up a nearby player or creature, or set them down. |

* Every player on the server can use all of them, in Survival too. Keys can be changed under **Options > Controls > Key Binds > Superpowers**.
* **Aiming the slam:** look at a spot while you are at the top of the jump to dive towards it (up to 40 blocks
  away). Look at the sky to drop straight down.
* **Aiming the throw:** you throw in the direction you face while holding. Look up for a higher, shorter throw.
* No ability causes fall damage, and none deals damage unless you enable it in the config.
* Cooldowns are 8 s for the slam, 10 s for the throw and none for flight. Pressing a key too early shows the time left above the hotbar.

## Flight

| You do | What happens |
|--------|--------------|
| **V** on the ground | Short crouch, then a burst about 4.5 blocks up into a hover |
| **V** while falling or jumping | Catches the fall |
| **W A S D**, **Space**, **Shift** | Move, climb and descend slowly while hovering |
| Hold **Sprint** (Left Ctrl) | Accelerate into fast flight. You fly where the camera looks |
| Keep holding | At 80% of top speed: high-speed pose, sonic boom, camera rumble, wider view |
| Tap **Shift** while sprinting | Lock the current speed. Tap again, or press **S**, to unlock |
| **S** | Brake |
| Let go of Sprint | Glide to a stop and hover |
| **V** in the air | Automatic landing: sinks, slowing near the ground. **V** again cancels it |
| Fly or hold Shift into the ground | Land. Coming in fast makes a heavy landing with a dust burst |
| **H** | Pick up the player or creature you aim at (or the nearest one close by), within 5 blocks |
| **H** again, or land | Release. Close to the ground they are set down on it |
| **Shift** (while being carried) | Let go |

The keys are your normal movement keys, so rebinding or toggle sprint and toggle sneak settings carry over.

* Flight ends if you die, touch water or lava, ride something, sleep, switch to spectator, change dimension or leave.
  Whoever you carry is released.
* Neither you nor a passenger takes fall damage from a flight. Protection lasts until landing.
* While flying, Sky Slam and Titan Throw are unavailable, and nobody can grab or carry you. Flying players are
  skipped by the Sky Slam shockwave. You cannot take off in the middle of another ability.
* Elytra gliding is blocked while flying.
* Armour stands and large creatures (over 1.5 wide or 3 tall) cannot be carried. Carrying slows you to 80%.

The feature list was modelled on the public description of
[Viltrumite Flight](https://modrinth.com/mod/viltrumite-flight/). No code or assets from that mod were used; it is
All Rights Reserved. This is not that mod and does not copy all of its features.

## 1. Build the JAR

You need:

* **JDK 25** (for example [Eclipse Temurin](https://adoptium.net/) or the Microsoft Build of OpenJDK). The mod
  itself targets Java 21.
* An internet connection. The first build downloads Gradle, Minecraft, Fabric and the animation library, and can
  take several minutes.

Extract the ZIP, open a terminal in the `SuperpowerMod` folder (the one containing `build.gradle`), then run:

```bat
:: Windows (Command Prompt)
gradlew.bat build
```

```bash
# macOS / Linux (PowerShell users: .\gradlew.bat build)
chmod +x gradlew
./gradlew build
```

Your mod is `build/libs/superpowermod-1.1.0.jar`.

If Gradle says it is running on the wrong Java version, point `JAVA_HOME` at your JDK 25 and run the command again.

**No local setup?** Push or upload the folder to a GitHub repository. The included workflow
(`.github/workflows/main.yml`) builds it and attaches the JAR to the run under **Actions**, as
`superpowermod-jar`.

**Updating an existing repository from 1.0.0:** on the repository page choose **Add file > Upload files**, drag in the
`src` and `config-example` folders, `gradle.properties` and `README.md`, and commit. Files with the same name are
replaced. The workflow file does not change.

## 2. Install

Put these in the `mods` folder of **the server and every player**. Everyone needs the same version of this mod;
remove the 1.0.0 JAR.

| Mod | Version | Required |
|-----|---------|----------|
| `superpowermod-1.1.0.jar` | the file you built | yes |
| [Fabric API](https://modrinth.com/mod/fabric-api) | for 1.21.11 | yes |
| [Player Animation Library](https://modrinth.com/mod/player-animation-library) | 1.1.12 for 1.21.11, Fabric | yes |
| Bendable Cuboids | for 1.21.11, Fabric | players only, recommended |

Also install [Fabric Loader](https://fabricmc.net/use/) for 1.21.11 (0.18.3 or newer).

**Bendable Cuboids** adds elbow and knee bends. The animations include bend keyframes for it. Without it the arms
and legs stay straight and everything else plays the same. For filming, install it.

Singleplayer works for Sky Slam, flight and carrying creatures. **Titan Throw needs a second player** (a server, or Open to LAN).

### Testing from the project folder

```bash
./gradlew runClient                              # singleplayer test of Sky Slam and flight
./gradlew runServer                              # first run stops: set eula=true in run/eula.txt
./gradlew runClient --args="--username Hero"     # in two more terminals, then join "localhost"
./gradlew runClient --args="--username Victim"
```

The development accounts are offline accounts, so set `online-mode=false` in `run/server.properties` for this
local test only. These dev clients do not include Bendable Cuboids.

## 3. Configure

### Server: `config/superpowermod.json`

Created on first start. A copy with the defaults is in `config-example/`. Save your edit and the next ability use
picks it up; no restart is needed. A file with a JSON mistake is reported in the log and ignored.

| `skySlam` setting | Default | Meaning |
|---|---|---|
| `cooldownSeconds` | 8 | |
| `jumpHeight` | 22 | Blocks risen before the dive (4 to 60) |
| `diveSpeed` | 2.4 | Blocks per tick |
| `aimRange` | 40 | Dive aiming distance; 0 = always straight down |
| `shockwaveRadius` | 9 | Reach of knockback and ring |
| `knockbackStrength` / `knockbackUpward` | 1.8 / 0.9 | Sideways and upward launch speed |
| `shockwaveDamage` | 0 | Health points (2 = one heart) |
| `breakBlocks` | true | Set false to protect your set completely |
| `blockRadius` / `blockDepth` | 4 / 2 | Crater size |
| `maxBlocks` | 250 | Most blocks one slam can break |
| `maxBlockHardness` | 25 | Harder blocks survive (obsidian is 50) |
| `dropBrokenBlocks` | false | Drop items from broken blocks |

| `titanThrow` setting | Default | Meaning |
|---|---|---|
| `cooldownSeconds` | 10 | |
| `grabRange` | 4.5 | Blocks |
| `holdTicks` | 30 | Hold time before the throw, 10 to 50 (20 = 1 second) |
| `throwStrength` / `throwUpward` | 2.8 / 0.9 | Forward and upward launch speed |
| `landingDamage` | 0 | Health points |

| `protection` setting | Default | Meaning |
|---|---|---|
| `protectBlockEntities` | true | Chests, furnaces, signs, beds, spawners and similar never break |
| `protectedBlocks` | `[]` | Extra ids, e.g. `["minecraft:diamond_block"]` |
| `protectNeighbours` | true | Also spares blocks touching a protected block |

| `flight` setting | Default | Meaning (speeds are blocks per tick; 1 = 20 blocks per second) |
|---|---|---|
| `enabled` | true | |
| `cooldownSeconds` | 0 | Starts when a flight ends |
| `hoverSpeed` / `verticalSpeed` | 0.35 / 0.35 | Slow movement, and climbing or descending |
| `maxSpeed` | 2.2 | Top speed, 0.5 to 3.5 |
| `acceleration` / `deceleration` / `brake` | 0.045 / 0.08 / 0.18 | Speed gained or lost per tick |
| `takeoffHeight` | 4.5 | Blocks, 1 to 12 |
| `allowMidAirStart` | true | |
| `carryEnabled` | true | |
| `carryPlayers` / `carryMobs` | true / true | |
| `carryRange` | 5 | Blocks |
| `carrySpeedMultiplier` | 0.8 | |
| `passengerCanLeave` | true | Set false for scenes where the passenger must not slip away |
| `excludedEntities` | `["minecraft:armor_stand"]` | Entity ids that can never be carried |
| `maxCarryWidth` / `maxCarryHeight` | 1.5 / 3 | Larger entities cannot be carried |

Flight settings apply from the next take-off. A file from 1.0.0 keeps working; missing flight settings use the
defaults (copy the `flight` section from `config-example/` to edit them).

With `passengerCanLeave` false, any flyer can hold a player until the flight ends. Use it only with people who agreed.

The crater never removes unbreakable blocks such as bedrock, water or lava source blocks, anything in the
`superpowermod:protected` block tag (doors, rails, anvils and a few more; extend it with a data pack), or blocks
the player may not break (Adventure mode, spawn protection, and claim mods that use Fabric's block break events).
Above ground level only plants and other walk-through blocks are removed, so walls stay standing.

**Block destruction is permanent.** Back up your world before filming.

### Player: `config/superpowermod-client.json`

Read when the game starts.

| Setting | Default | Meaning |
|---|---|---|
| `cameraShake` | true | Shake on impacts |
| `cameraShakeStrength` | 1 | 0 to 4 |
| `firstPersonArms` | true | Show your animated arms in first person while grabbing and throwing |
| `particleDensity` | 1 | 0.25 to 2 |
| `flightFovEffect` | true | Wider view at speed; the game's FOV Effects slider also scales it |
| `flightFovStrength` | 1 | 0 to 2 |

### Filming tips

* Film from a third camera account or in third person (**F5**). The poses are designed to be seen from outside.
* A spectator or distant camera sees the particles up to 128 blocks from the impact.
* For retakes, set both `cooldownSeconds` to 0.

## Animations

Eighteen keyframe files in `src/main/resources/assets/superpowermod/player_animations/`:

| File | Used for | Plays |
|---|---|---|
| `slam_jump.json` | crouch and launch | once, holds last pose |
| `slam_fall.json` | front flip, then dive | loops the dive |
| `slam_land.json` | three-point landing and rise | once |
| `titan_grab.json` | lunge, grab, lift | loops the strain |
| `titan_throw.json` | wind-up, release at 0.5 s, follow-through | once |
| `target_held.json` | victim kicking in the grip | loops |
| `target_flying.json` | victim tumbling | loops |
| `target_land.json` | victim crashing and getting up | once |
| `flight_takeoff.json` | crouch and launch | once, holds last pose |
| `flight_hover.json` | upright hover | loops |
| `flight_cruise.json` / `flight_sonic.json` | stretched out / one fist ahead | loops |
| `flight_descend.json` | automatic landing | loops |
| `flight_land.json` | touchdown and rise | once |
| `flight_carry.json` / `flight_carry_fast.json` | flyer holding a passenger | loops |
| `flight_carried.json` / `flight_carried_fast.json` | passenger | loops |

Body tilt towards the camera and banking into turns are added in code (`client/FlightLeanModifier.java`).
Carried creatures keep their normal model and animation.

The abilities animate each player's own model and skin, so the mod ships **no separate 3D model files**.

If you change an animation's timing, update `common/Timing.java` to match. If you move the throwing arm, also
update `common/GripPath.java`, which places the victim relative to the thrower. Passenger placement in flight is
in `common/CarryPath.java`.

## Project layout

```
src/main/java/com/superpowermod/
  ability/   server logic: sessions, shockwave, block protection, targeting
  client/    animations, particles, camera shake, keys
  common/    cues, timings, grip and carry paths, jump and flight physics (shared by both sides)
  config/    server config
  network/   five packets: activate, animation cue, impact effect, flight request, flight state
  mixin/     camera shake and field of view (client), anti-flying kick (server)
src/main/resources/
  fabric.mod.json, superpowermod.mixins.json
  assets/superpowermod/  animations, sounds (synthesised for this mod), language, icon
  data/superpowermod/    protected block tag
```

The server decides everything (targets, cooldowns, movement, blocks) and tells nearby clients which animation each
player is in. Player movement in Minecraft is run by the player's own game, so the server sends velocities and the
clients position a grabbed player each tick.

In flight, the flyer's own game moves them (so steering has no delay). The server starts and ends flights, validates
every request, limits speed, owns the passenger and tells viewers what to show. Vanilla's "flying is not enabled"
kick is suppressed only for players this mod is flying or carrying.

## Known limitations

* Flight is not compiled against Minecraft or played yet (see below). Speed, poses and positioning may need tuning
  after you see them in game.
* The speed limit stops sustained cheating, but it is not an anti-cheat: a modified client can still use short bursts
  up to the limit's allowance.
* A carried player may snap back when dragged tightly around corners, because the vanilla server still checks their
  movement against walls.
* Other players see a passenger delayed along with the rest of the network traffic.
* With high ping, a held or thrown player may jitter, and the camera account sees them slightly delayed.
* A grabbed player cannot break free.
* After an ability, you may need to press your movement key again.
* First person shows arms only during grab and throw; the other animations, including flight, are visible in third
  person (F5).
* Fabric servers only. Paper and Spigot are not supported. Anti-cheat plugins or mods may object to the movement.
* Other mods that animate or move players may conflict.

## What has been checked

Done:

* Version 1.0.0 built successfully against real Minecraft on GitHub Actions.
* All 1.1.0 Java sources compile with `javac` against **stand-in classes**. This catches mistakes inside the mod's
  own code. It does **not** prove that Minecraft and Fabric method signatures or mixin targets are right.
* A **simulated** server and client (also stand-ins, with network delay) ran take-off, hover, acceleration, steering,
  braking, landing, carrying players and creatures from both sides, interruptions, cheating, walls and up to 1 second
  of ping.
* The same simulation gave identical server-side results for Sky Slam and Titan Throw before and after the change.
* All eighteen animations load and play in the Player Animation Library's own loader and playback code, compiled from
  its 1.21.11 source. Poses were previewed with a custom renderer, not in Minecraft. The original eight files are
  unchanged.

Not done:

* A real Gradle build of 1.1.0, a game launch, a mixin check, real multiplayer testing, or listening to the sounds in
  game.

If the build fails, likely places are `mixin/`, `client/FlightWindSound.java`, `client/FlightLeanModifier.java`,
`network/FlightStatePayload.java` and `ability/AbilityManager.java`. Send the full error text.

### In-game checklist

Use Survival, a dedicated server (or Open to LAN) and two players.

1. V on flat ground: crouch, rise, hover. Wait 10 seconds: no drifting, no kick.
2. W, A, S, D, Space, Shift. Then hold Sprint, steer with the camera, hear the boom, try the speed lock and S.
3. V high up: smooth landing, no damage. Then dive into the ground at full speed.
4. H on the second player: both screens show the carry. Fly fast and turn. Release high up, then low down.
5. Pick them up again; the passenger presses Shift. Also carry a pig.
6. While carrying, have one player disconnect; also touch water.
7. Sky Slam and Titan Throw, before and after flying.
8. Check the server log for errors.

## Rights

The code, animations, sounds and icon were created for your project; pick the licence you want in
`fabric.mod.json`. The Gradle wrapper (Apache-2.0) was copied from Fabric's example mod. Dependencies keep their own
licences.
