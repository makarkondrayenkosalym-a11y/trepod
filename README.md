# Alien Tripod — Forge 1.20.1

This repository contains the three-legged cinematic walker project.

**Version:** 3.3.3


## 3.3.3 — Keep every articulated leg solved when client contact data is missing
- Removed the fallback that reset an unsupported or temporarily unsampled limb to the raw Blockbench rest pose. That path could leave one of the long legs visibly horizontal while the other two were articulated.
- When no confirmed server anchor or local collision sample is available, the client now solves the limb toward its projected ground position under the current chassis. This is strictly visual fallback: it is not synchronized, is not treated as a planted support and cannot move the server chassis.
- During a degenerate IK frame, preserve the procedural pose calculated for that frame and clear only the solver's continuity history, rather than snapping all joints back to their neutral source rotations.
- Added tests for fallback selection and for preserving priority of confirmed server anchors, swing starts and sampled surfaces.

## 3.3.1 — Correct the real feet, lower struts and third-leg touchdown
- Recomputed all three distal sole centres from the nested cube and leg-group rotations in exxxe.bbmodel. Server anchors and client IK now share one source of truth.
- Corrected the complete hip-to-sole vectors. The previous constants shortened the actual ankle-to-sole beam from 10.6–11 blocks to about 3 blocks; real lower-section lengths are 176.175, 176.175 and 170.100 ModelPart units.
- Added eight blocks of loaded stance compression so the knees and hocks bend instead of leaving the long legs almost fully extended.
- Replaced phase-baseline touchdown targeting. The third leg could be sent 14–15 blocks behind the support line; the new target predicts the body's actual 6.22-block travel during swing.
- Reduced stride to 16 blocks and lift to 5 blocks, within the measured reach of this rig.
- Corrected swept lower-strut collision height to its actual 11.2 blocks and added regression tests for all three toes, shared sole anchors, root compression and touchdown prediction.

## 3.3.0 — Keep all three legs in a true neutral ground stance
- Fixed idle-foot initialization that applied three different walking-phase offsets to a stationary model; one leg could start more than 11 blocks away from its authored sole point and be pulled into a horizontal pose before the tripod moved.
- All three initial foot anchors now sample their actual neutral Blockbench sole positions. Each anchor stores its own gait-coordinate baseline, so support compensation starts at zero for every leg rather than inheriting the global staggered phase.
- New swing landings are calculated relative to the leg's baseline and rebase at the start of the next stance. Client-side contact probes use neutral sole coordinates whenever the entity is stopped.
- Added regression tests for all three staggered startup phases, zero-extension touchdown and the complete support-stride range.

## 3.2.9 — Monumental stride, deep weight transfer and ground impact
- Increased the walking stride to 28 blocks, toe lift to 13.5 blocks and cycle period to 220 ticks, with 74% of the cycle spent on loaded support.
- Added a wider 4.2-block lateral gather, more pronounced hock fold and a longer high hold before a slow touchdown.
- Dense swept-volume validation now checks 15 points through the complete airborne leg path.
- Increased chassis compression, lateral weight transfer, fore-aft inertia and delayed rebound on each landing.
- Added a broad ground-hugging dust burst, surface-block fragments and low-pitched metallic/rumble impact sounds on confirmed foot plants.

## 3.2.8 — Cinematic heavy strides and massive foot plants
- Increased the stride sweep to 24 blocks and the lifted sole arc to 10.5 blocks, with a slower 190-tick gait and 72% loaded stance.
- Added a short under-body gather before the leg throws forward, then extended the high hold and slowed the final touchdown.
- Expanded valid landing reach to 92% of stride and increased the swept-volume samples from 7 to 11 so the larger arc is still checked against real collision shapes.
- Increased chassis compression, countershift and delayed rebound on each heavy footfall.

## 3.2.7 — Calibrate the root from all three ground contacts
- Replaced the stale ROOT_Y value that was scaled with MODEL_SCALE/9 while the model geometry used MODEL_SCALE.
- ROOT_Y is now computed from the three actual recentered hip pivot heights and the measured hip-to-sole endpoints from bone10, bone6 and bone11.
- The flat-ground regression test asserts that all three soles are within 0.625 world block of the support plane; the previous root offset left them about 22 blocks above it.

## 3.2.5 — Correct the real ankle pivot and Blockbench/world scale
- The bundled toe endpoint data is hip-to-sole, not ankle-to-sole. The previous solver subtracted the complete 458–469-unit leg vector at the ankle, collapsing the IK reach and folding the legs under the chassis.
- The ankle-to-sole vector is now derived from the actual neutral hip, knee, hock and ankle pivots for each leg, including the rear leg's (-90, 80, -90) source rotation.
- The same short, pivot-derived toe vector is used by ankle targeting and sole alignment; the complete hip-to-sole vector is retained only as the neutral endpoint measurement.
- Client and server foot anchors now convert Blockbench pixels to world blocks using MODEL_SCALE / 16, so collision anchors and visible distal soles share the same footprint.

## 3.2.4 — Grounded steering, route smoothing and stable knee planes
- Removed the competing vanilla LookControl yaw path, including heat-ray charging. The surface walker now owns chassis heading and synchronizes entity/body/head yaw together.
- Added angular acceleration and braking instead of snapping the 81-block chassis toward each one-block route node.
- The walker steers toward the furthest collision-checked look-ahead point, reducing grid-shaped zig-zagging, and its gait cadence brakes before the player stand-off distance.
- Preserved each leg's IK bend plane across near-straight singularities so the rear limb cannot suddenly fold across the chassis.
- Kept the authored toe vector in its actual assembly frame; only the terrain-slope correction is transformed into the chassis frame.

## 3.2.3 — Lock the feet to ground and stop joint branch flips
- A missing server-side foot anchor no longer disables the client IK. The renderer performs a visual-only collision-shape probe and seats the foot against the nearest real surface without inventing a network/physics support point.
- Each leg initializes its own surface sample, so a rear leg that finds terrain later no longer inherits zero/stale contact offsets from another leg's first frame.
- All three articulated links and the ankle now use deterministic shortest-arc rotations. Euler output is unwrapped against the previous pose, including the equivalent ZYX branch, to prevent the rear limb from appearing to spin 360 degrees at angle boundaries.
- When no real collision surface can be sampled, the affected leg returns to its authored neutral pose instead of retaining a half-solved procedural bend.

## 3.2.2 — Align the real toe, not the lower leg beam
- The final ankle correction now uses the authored ankle-to-sole vector transformed into the foot part's own neutral frame. The previous solver used the hock-to-ankle beam as the toe's rest direction, which rotated the long toe assembly around the wrong axis, most noticeably on the rear `bone6` limb.
- Re-aligned the right-side `bone11` support anchor to the actual distal toe end face in the bundled Blockbench source.
- Reduced excess chassis roll/pitch and sensor oscillation while keeping contact-driven body weight transfer and terrain slope alignment.
- Keeps the three-leg `bone10` / `bone6` / `bone11` rig, three-link IK, 81-block scale, surface gait, heat ray, stomps and original source model.

## 3.2.1 — Reject unverified support contacts
- The server no longer substitutes a chassis-height coordinate when an initial foot surface probe fails. Each of the three legs tracks whether its contact was actually confirmed; unconfirmed feet are excluded from the two-support chassis solve and are not replicated as planted anchors.
- A leg without a confirmed takeoff surface retries a real contact probe at a bounded interval and holds the gait at take-off until it can safely complete the step.
- The client distinguishes an anchor that has not arrived yet from a server-sampled no-contact result. Failed client collision probes preserve the last valid terrain sample instead of overwriting offsets and slope with a zero-valued fallback.
- Keeps the three-leg `bone10` / `bone6` / `bone11` rig, three-link IK, 81-block scale, stomp and heat-ray combat, original model, sounds, particles and Forge 1.20.1 compatibility.

## 3.2.0 — Separated gait clock, verified swing paths and render-synchronous IK
- Added `TripodGaitController` as the single owner of leg phase, speed, step stage and stance/swing progress. The surface walker now handles route planning, loaded-world surface probes, foot anchors and body movement rather than owning a second copy of the gait clock.
- The gait no longer runs freely when the chassis is blocked. A new take-off waits for a verified landing surface and a swept foot-volume clearance test; if no safe landing is found, the clock holds at take-off and retries on a bounded interval. A swing already in progress is allowed to finish and plant before the machine freezes.
- The active swing's world heading is synchronized once at take-off. A turning chassis can no longer rotate the airborne foot arc sideways halfway through its flight. Player-directed stomps must fit the normal one-step reach and pass the same clearance test.
- Client IK now uses Minecraft's interpolated entity position and yaw, interpolates the synchronized swing progress between ticks, and gradually aligns the toe to the landing surface normal. This removes the mismatch between server-world foot anchors and a client model drawn at an older interpolated entity transform.
- With one leg airborne, the visual chassis balance projects onto the line between the two planted supports instead of leaning to their midpoint. Collision-shape probes remain tick-bounded; the new swept-step retry is throttled and never force-loads chunks.
- Added deterministic gait tests for two-support stability, non-overlapping swing windows, stage coverage, stride speed and pause/resume phase behavior.
- Keeps the original Blockbench model, all three segmented legs, 81-block scale, Forge 1.20.1 / 47.2.0, AI goals, heat ray, stomp damage, particles and mechanical sounds. No GeckoLib dependency or animation JSON is used: this repository uses its custom vanilla `HierarchicalModel` and `MobRenderer`.

## 3.1.9 — Radial outward knee plane
- Replaced the bend-side guess based on the source beam's local slant with a radial pole derived from each hip's position around the chassis. The pole is transformed into the leg's neutral local frame before solving, so all three knees bow away from the central body even when one leg has a very different authored rotation.
- The pole is projected onto the plane perpendicular to the actual ankle reach. Authored joint directions remain as a deterministic fallback only when the radial direction degenerates.
- Preserves the smooth length-exact three-link arc, 18-block stance sweep, 6-block toe lift and confirmed ground-contact targets.

## 3.1.8 — Smooth three-link cinematic gait
- Replaced the free-running FABRIK bend with a length-exact three-link arc solver. The knee and hock now follow one continuous, controlled curve rather than folding into an inward knee plus a sharp reverse kink; the arc is aimed back onto the exact planted ankle target.
- The authored leg pole is retained, but the first section curves to the opposite side of its rest slant so the outer knees open away from the chassis.
- During recovery, the hock takes a deeper controlled bend before the foot reaches forward to plant. Increased the toe lift from 5 to 6 blocks and reduced the sideways recovery sweep from 2.8 to 2.3 blocks for a more deliberate forward step.
- Keeps the 18-block stance sweep, source-measured toe assemblies, 81-block rig and server-authored collision contacts.

## 3.1.7 — Hock-side lock and safe reach envelope
- Added a second, independent pole-side correction for the hock. The knee and hock can no longer settle on opposite sides of their intended bend plane after a near-straight FABRIK solve; the correction is a 180-degree rotation around the knee-to-ankle axis and preserves both adjoining link lengths.
- Changed the planted sweep from 24 to 18 blocks. Geometry measurements showed that the unusual bone6 limb had only about 3.2 model pixels of reach reserve at the old 24-block stride endpoint, leaving no tolerance for chassis pitch or uneven ground. The new 18-block sweep gives it roughly 24 pixels of reserve while retaining a 9-block forward reach.
- Keeps the full toe vectors, 81-block rig height, ground-locked support anchors and synchronized gait timing.

## 3.1.6 — Mirrored-knee singularity guard
- Added a final pole-side check after the 3-link FABRIK solve. If the knee converges to the mirrored solution near full extension, the knee and hock are reflected together through the reach axis onto the authored bend side.
- The correction is a true reflection in the pole plane, not a positional projection: it preserves every segment length and the solved ankle target exactly.
- Keeps the 3.1.5 source-measured sole centres and matching server/client contact coordinates.

## 3.1.5 — Source-aligned toe contacts and length-preserving IK
- Recalculated the ground anchor for each leg from the centre of its actual distal toe face in `exxxe.bbmodel`. Server movement, client stance prediction and IK now share the same three contact coordinates; the previous anchors were offset by up to about 3 blocks from the visible rear/middle toe.
- Replaced the previous ankle-to-toe corner vectors with the centre of each toe end face. This removes a false sideways offset introduced by using one extreme vertex instead of the real contact centre.
- Reworked the FABRIK pass so all seed and fallback directions remain in the authored target/pole plane. Removed the post-pass joint projection, which altered link lengths after the solver had restored them. Added convergence tolerance and up to 24 iterations.
- Preserves the original 81-block rig, source toe geometry, 24-block planted sweep and server-authoritative collision contacts.

## 3.1.4 — Pole-stabilized three-joint IK
- The solver now derives each leg's bend plane from its actual authored hip-to-knee offset instead of assuming a fixed X direction. This accounts for the unusual rear `bone6` rotation as well as the left/right splay.
- Both internal joints are kept on that pole plane during FABRIK iterations. This prevents a nearly straight leg from rolling through its reach axis and choosing the opposite bend solution, which can make a rear knee or hock kick upward even when its foot target is on the ground.
- Added a safe fallback pole based on the axis least aligned with the reach direction, avoiding a zero bend vector when a leg points along the prior fallback axis.
- Preserves the full toe-chain measurements, original approximately 81-block rig height, 24-block planted sweep and server-authoritative ground anchors.

## 3.1.3 — Full toe-chain ground IK
- Replaced the incorrect 11-block lower-link approximation with the measured ankle-to-sole vectors from all three original Blockbench feet (about 28.7–29.4 blocks each). The actual authored toe geometry is now part of the IK reach calculation rather than being ignored.
- Restored the original root offset and full approximately 81-block rig height; the whole model is no longer shifted downward to compensate for an incorrect foot-length assumption.
- Set the planted sweep to 24 blocks and the outward recovery arc to 2.8 blocks so the two supporting legs stay inside the measured upper-link reach. Retains the 5-block swing lift and 1.32× far-pursuit cadence.
- Keeps server-authored foot contacts, slope sampling, multi-joint FABRIK and collision-checked landings.

## 3.1.2 — Interim root-offset experiment (superseded)
- Tested a whole-rig vertical shift while investigating the unreachable rear foot. That adjustment was reverted in 3.1.3 after the actual discrepancy was found in the omitted length of the authored toe assembly.

## 3.1.1 — Long-distance film gait
- Increased the planted sweep from 24 to 30 blocks, the toe lift from 4.2 to 5 blocks and the outward recovery arc from 2.8 to 3.3 blocks. The leg now reaches farther before the chassis is pulled after it.
- Raised the far-pursuit gait ceiling from 1.18× to 1.32× and spread the distance ramp across 24–160 blocks, so a distant target produces a committed long march rather than an early, barely noticeable speed increase.
- The support-driven chassis solver now permits a small reverse correction and a wider lateral pull. During turns, the upper tower can settle over the two planted supports instead of only accepting forward motion.
- Preserved the 160-tick base cycle, synchronized world-space foot contacts, collision-checked landings and the approximately 81-block rig.

## 3.1.0 — Loaded-foot balance and asymmetric recovery
- Chassis lean, roll, pitch and terrain balance now use the exact server-published positions of the two planted feet, including their real fore/aft stride offsets and height differences.
- The swing lift now gathers the toe early and lowers it over a longer arc, with smooth acceleration at lift-off, the top and touchdown.
- Client surface searches are centered on each server-published foot height and scan down to the same 3.375-block limit as the server, preserving terrain slope and height response when a foot plants below the chassis.
- The hock folds more deeply while the foot is airborne, then releases for a deliberate ground plant.

## 3.0.9 — Film-weight gait and authoritative foot contacts
- The server now synchronizes all three planted world-space foot anchors. Client IK uses those exact contacts rather than re-guessing a different block with a local raycast.
- The chassis is primarily pulled by the two planted supports. The independent ground stepper is retained only as a collision-checked recovery path when support motion is unavailable.
- Restored a longer 24-block planted sweep, raised the recovery arc to 4.2 blocks and widened its lateral reach to 2.8 blocks. The full three-leg cycle now takes 160 ticks for a heavier, more deliberate pace.
- Increased the hock fold through mid-swing so the leg visibly gathers underneath before reaching down to plant.

## 3.0.8 — Corrected rear-leg IK joint coordinate frames
- Corrected the inverse-kinematics coordinate chain: the authored hip rotation is no longer applied a second time when solving the knee and hock directions. This specifically fixes the large neutral rotation on the rear `bone6` limb, which previously skewed its lower joints and could leave the foot unable to reach the ground.
- Preserved the world-space ground contact target, all three articulated limbs, the original colossal scale and the 3.0.7 synchronized swing timing.

## 3.0.7 — Synchronized swing timing and softer steps
- The server now synchronizes the active leg's exact swing progress. Client IK, toe lift, reach and hock articulation use that same progress instead of mixing the swing flag with an independently interpolated phase.
- Shortened the planted sweep from 24 to 18 blocks, reduced toe lift from 4 to 2.5 blocks and softened the lateral recovery arc.
- Changed toe lift to a squared-sine profile with zero vertical speed at take-off and touchdown, reducing abrupt foot snaps.
- Preserved ground-first support selection, conservative contact heights, route-driven chassis steps, the 120-tick cycle, terrain-aware balance and the colossal three-legged rig.
- Forge 1.20.1 / 47.2.0 / Java 17. CI build and live-game animation testing are required.

## Three-leg surface gait (current 3.1.x rig)
- The exact Blockbench rig has three active mechanical legs: bone10, bone6 and bone11. There are no hidden spare support legs.
- One leg at most is in recovery at a time; the other two remain planted on sampled collision surfaces. The 70% stance / 30% swing split and 120-degree phase spacing guarantee non-overlapping swing windows.
- The travelling wave uses an 18-block planted sweep, 6-block toe lift, 2.3-block outward recovery arc and 160-tick base cycle.
- Server world-space anchors determine the real landing points and footfall effects. Surface queries inspect loaded collision shapes only; unsupported landings are rejected and chunks are never force-loaded.
- Client smooth three-link IK solves the four-part mechanical strut to the same synchronized foot anchor. The knee and hock follow a length-exact curved path, the sole aligns to sampled slopes, and the chassis balances over the two actual support contacts.
- The support centroid includes terrain-contact offsets and is eased over time. Chassis lean, pitch and fore/aft weight transfer now respond to the real contact points rather than only the neutral model pivots.
## Player search and patrol
- When no player is nearby, it chooses long patrol destinations through loaded terrain.
- It detects and pursues the nearest non-spectating player within 216 blocks, moving toward the player's actual position and stopping roughly 16.31 horizontal blocks away; player facing direction no longer sends the walker behind the player.
- Player searching and patrol happen only while the entity's chunk is loaded; Minecraft does not tick entities across unloaded chunks or teleport them across the world.

## Model skeleton
- Uses the exact user-supplied \`model-source/exxxe.bbmodel\` with 93 cube elements and 10 groups.
- The redundant \`bone5\` wrapper is flattened into the torso because both pivots and rotations are identical.
- The three visible legs use procedural knee and ankle bones at build time; all other model geometry and material atlas generation remain in place.

## Mechanical sounds
- Original sound design is generated during the build. The step now layers a deep sub-bass ground shock, a low steel-body resonance, several metallic plate modes, a short initial crack and a long mechanical rumble. Step playback is louder and lower-pitched; no copyrighted film recording is included.

## Visceral compatibility
- The entity inherits from \`IronGolem\` so material systems can identify it as a golem, but the entity remains corpse/ragdoll enabled.
- To suppress blood, set the head, body and all three active legs to \`Metal\` in Visceral's \`K → Mobs and weapons\` screen. On old profiles, also turn off \`Limb loss\` and \`Dismemberment\` if previously enabled.

## Build
GitHub Actions runs \`gradle --no-daemon build\` on Java 17 and uploads \`Alien-Hexapod-3.3.1\`.
