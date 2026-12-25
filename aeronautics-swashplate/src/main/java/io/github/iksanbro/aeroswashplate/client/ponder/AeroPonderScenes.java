package io.github.iksanbro.aeroswashplate.client.ponder;

import com.simibubi.create.content.redstone.analogLever.AnalogLeverBlockEntity;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.instruction.TickingInstruction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The Ponder scenes. The structures are written by tools/ponder_schematics.py with the same positions.
 */
public final class AeroPonderScenes {
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private AeroPonderScenes() {
    }

    // ------------------------------------------------------------------------------------------------------------

    public static void rotorMount(final SceneBuilder builder, final SceneBuildingUtil util) {
        final CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("rotor_mount", "Rotor Mount: blades on free bearings");
        scene.configureBasePlate(0, 0, 7);
        scene.showBasePlate();
        scene.idle(10);

        final BlockPos motor = util.grid().at(3, 1, 3);
        final BlockPos ring = util.grid().at(3, 2, 3);
        final BlockPos mount = util.grid().at(3, 3, 3);
        scene.world().showSection(util.select().position(motor), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(ring), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(mount), Direction.DOWN);
        scene.idle(15);

        scene.overlay().showText(90)
                .text("The shaft runs straight through the Rotor Mount. Its middle stays where it is, each of its four sides is a bearing for a blade")
                .pointAt(util.vector().blockSurface(mount, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(100);

        final Selection sails = blades(util, mount, 2);
        final Selection connectors = connectors(util, mount, 2, true);
        final ElementLink<WorldSectionElement> rotor = scene.world().showIndependentSection(sails, Direction.DOWN);
        scene.world().configureCenterOfRotation(rotor, util.vector().centerOf(mount));
        scene.idle(15);
        scene.overlay().showText(90)
                .text("Whatever is attached to a side becomes a blade of its own, which can turn about that side: that is its pitch. Blades are made of symmetric sails, which push both ways")
                .pointAt(util.vector().topOf(mount.east(2)))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(100);

        scene.world().showSectionAndMerge(connectors, Direction.DOWN, rotor);
        scene.idle(15);
        scene.overlay().showText(80)
                .text("A Pitch Link Connector goes on the edge of every blade, best on the leading edge")
                .pointAt(util.vector().centerOf(mount.east(2).north()))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);

        showLinks(scene, util, mount, 2, true, ring, 160);
        scene.overlay().showText(150)
                .text("A Pitch Link joins two points: click a connector, then the swashplate ring or another connector. A link is at most 3 blocks long, a connector holds at most 4 links")
                .pointAt(util.vector().centerOf(ring))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(160);

        scene.overlay().showText(90)
                .text("Links are not physical: they pass through blocks. Sneak and use a wrench on a link to take it off again")
                .pointAt(util.vector().centerOf(ring.east()))
                .placeNearTarget();
        scene.idle(100);

        scene.world().setKineticSpeed(util.select().fromTo(motor, mount), 16);
        scene.world().rotateSection(rotor, 0, 360, 0, 160);
        scene.overlay().showText(140)
                .text("When the shaft turns, the mount assembles: the blades turn with its hub, and the links set their pitch from the ring")
                .pointAt(util.vector().topOf(mount))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(160);

        scene.overlay().showText(110)
                .text("A connector belongs to the block it sits on and to nothing else: glue or sails next to it never join two blades")
                .pointAt(util.vector().centerOf(mount.east(2).north()))
                .placeNearTarget();
        scene.world().rotateSection(rotor, 0, 360, 0, 120);
        scene.idle(120);
        scene.markAsFinished();
    }

    // ------------------------------------------------------------------------------------------------------------

    public static void rings(final SceneBuilder builder, final SceneBuildingUtil util) {
        final CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("swashplate_rings", "Swashplate: tilt ring and thrust ring");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        final BlockPos motor = util.grid().at(2, 1, 2);
        final BlockPos lower = util.grid().at(2, 2, 2);
        final BlockPos upper = util.grid().at(2, 3, 2);
        final BlockPos mount = util.grid().at(2, 4, 2);
        scene.world().showSection(util.select().position(motor), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(lower), Direction.DOWN);
        scene.idle(10);
        scene.world().setKineticSpeed(util.select().fromTo(motor, mount), 16);

        scene.overlay().showText(80)
                .text("The Tilt Control Ring sits on the rotor shaft, under the rotor, its casing down and its ring at the top. The shaft runs through it")
                .pointAt(util.vector().blockSurface(lower, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);

        scene.world().setBlock(lower.north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), false);
        scene.world().showSection(util.select().position(lower.north()), Direction.SOUTH);
        scene.idle(10);
        scene.overlay().showText(110)
                .text("Every side reads redstone. A powered side moves away from the rotor, so the ring leans towards it: cyclic pitch, and the craft tilts that way. Equal signals on all sides move the whole ring towards the rotor")
                .pointAt(util.vector().blockSurface(lower, Direction.NORTH))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(120);
        scene.world().hideSection(util.select().position(lower.north()), Direction.UP);
        scene.idle(10);
        scene.world().setBlock(lower.north(), Blocks.AIR.defaultBlockState(), false);

        scene.overlay().showText(200)
                .text("On the casing of every side: the pitch at 100% (signal 15) and signal mixing in the upper row, two frequency slots in the lower row, like a redstone link, so every side can also listen to a frequency of its own. The autopilot mode makes the signal the angle of the craft: it takes that angle, keeps it, and is level without a signal")
                .pointAt(util.vector().blockSurface(lower, Direction.NORTH))
                .placeNearTarget();
        scene.idle(210);

        scene.world().showSection(util.select().position(upper), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(mount), Direction.DOWN);
        scene.idle(10);
        scene.overlay().showText(110)
                .text("The Thrust Control Ring goes on it, casing up: its turning ring rides on the tilt ring at the joint, like the two halves of a real swashplate. It turns with the rotor, and the pitch links attach to it")
                .pointAt(util.vector().blockSurface(upper, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(120);

        // the marks are on the casing
        final Vec3 plusMark = util.vector().blockSurface(upper, Direction.WEST).add(0, 5 / 16.0, 0);
        final BlockPos plusWire = upper.west();
        final BlockPos minusWire = upper.east();
        scene.overlay().showText(110)
                .text("It has two redstone inputs on opposite faces, marked + and −. Each also has two frequency slots of its own. A wrench used on another side face moves the + there")
                .pointAt(plusMark)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(120);

        scene.world().showSection(util.select().fromTo(plusWire.west().below(2), plusWire), Direction.EAST);
        scene.idle(15);
        signal(scene, util, plusWire, plusWire.west(), 15);
        scene.idle(10);
        scene.overlay().showText(170)
                .text("A signal on the + face lifts both rings together: more pitch for every blade, and the thrust grows with it, evenly: about a second for the full way, and only while the shaft turns. The tilt ring under it only tilts, the thrust stays")
                .pointAt(plusMark)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(180);

        scene.world().showSection(util.select().fromTo(minusWire.below(2), minusWire.east()), Direction.WEST);
        scene.idle(15);
        signal(scene, util, minusWire, minusWire.east(), 15);
        scene.idle(10);
        scene.overlay().showText(110)
                .text("The − face works against it, and what counts is the difference: with the same signal on both, the rings stand as they were built, without thrust")
                .pointAt(util.vector().centerOf(minusWire))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(120);

        signal(scene, util, plusWire, plusWire.west(), 0);
        scene.idle(10);
        scene.overlay().showText(90)
                .text("Alone, the − lowers the rings: reverse thrust")
                .pointAt(util.vector().blockSurface(upper, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(100);
        scene.markAsFinished();
    }

    // ------------------------------------------------------------------------------------------------------------

    public static void coaxial(final SceneBuilder builder, final SceneBuildingUtil util) {
        final CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("coaxial", "Coaxial rotors with a repeater ring");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.55f);
        scene.setSceneOffsetY(-2.5f);
        scene.showBasePlate();
        scene.idle(10);

        final BlockPos motor = util.grid().at(3, 1, 3);
        final BlockPos upper = util.grid().at(3, 3, 3);
        final BlockPos mount1 = util.grid().at(3, 4, 3);
        final BlockPos repeater = util.grid().at(3, 7, 3);
        final BlockPos mount2 = util.grid().at(3, 8, 3);

        scene.world().showSection(util.select().fromTo(motor, mount1), Direction.DOWN);
        final ElementLink<WorldSectionElement> rotor1 = scene.world().showIndependentSection(
                blades(util, mount1, 2).add(connectors(util, mount1, 2, true)), Direction.DOWN);
        scene.world().configureCenterOfRotation(rotor1, util.vector().centerOf(mount1));
        scene.idle(15);
        scene.overlay().showText(80)
                .text("A coaxial pair: the lower rotor is built as usual, with its tilt and thrust rings")
                .pointAt(util.vector().blockSurface(upper, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);

        scene.world().showSection(util.select().fromTo(mount1.above(), repeater), Direction.DOWN);
        scene.idle(10);
        scene.overlay().showText(140)
                .text("The Repeater Ring goes on the shaft of the lower rotor, right under the upper Rotor Mount. It can sit right on the lower mount, or with shafts between them as here. It has two rings on each other: rods along the shaft tie the lower one to the turning ring of the lower rotor, so it stays parallel to it, and the upper one turns with the upper rotor and takes its links")
                .pointAt(util.vector().blockSurface(repeater, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(150);

        scene.world().modifyBlockEntity(repeater, RepeaterRingBlockEntity.class, ring -> ring.setReversing(true));
        // the reverse switch sits in the middle of the lower cap
        final Vec3 reverseSlot = util.vector().blockSurface(repeater, Direction.WEST).add(0, -6 / 16.0, 0);
        scene.overlay().showText(100)
                .text("Switch its Reverse on (the setting in the middle of the lower cap): the shaft above it turns the other way, no gearbox needed")
                .pointAt(reverseSlot)
                .placeNearTarget();
        scene.idle(110);

        scene.world().showSection(util.select().position(mount2), Direction.DOWN);
        final ElementLink<WorldSectionElement> rotor2 = scene.world().showIndependentSection(
                blades(util, mount2, 2).add(connectors(util, mount2, 2, false)), Direction.DOWN);
        scene.world().configureCenterOfRotation(rotor2, util.vector().centerOf(mount2));
        scene.idle(15);
        showLinks(scene, util, mount1, 2, true, upper, 120);
        showLinks(scene, util, mount2, 2, false, repeater, 120);
        scene.overlay().showText(110)
                .text("The upper rotor turns the other way and gets mirrored blades, so it pushes the same way. Put its connectors on its own leading edge, the mirror image of the lower rotor, like the pitch horns of a real coaxial head")
                .pointAt(util.vector().topOf(mount2.east(2)))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(120);

        scene.world().setKineticSpeed(util.select().fromTo(motor, repeater), 16);
        scene.world().setKineticSpeed(util.select().position(mount2), -16);
        scene.world().rotateSection(rotor1, 0, 360, 0, 200);
        scene.world().rotateSection(rotor2, 0, -360, 0, 200);
        scene.idle(10);
        scene.overlay().showText(130)
                .text("Their torques cancel through the physics: each rotor drags on the air and its bearing passes that on to the craft. Two rotors with the same pitch turning opposite ways push back alike, as on a real coaxial helicopter, so the craft does not turn")
                .pointAt(util.vector().blockSurface(repeater, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(140);

        // (the "+" is in the west, on the upper cap)
        scene.world().setBlock(repeater.west(), Blocks.REDSTONE_BLOCK.defaultBlockState(), false);
        scene.world().showSection(util.select().position(repeater.west()), Direction.EAST);
        scene.overlay().showText(140)
                .text("Differential pitch: the repeater has two inputs on opposite faces too. A signal on the + face gives the upper rotor more pitch and the lower one less. Their torques no longer cancel, and the craft turns")
                .pointAt(util.vector().blockSurface(repeater, Direction.WEST).add(0, 6.5 / 16.0, 0))
                .placeNearTarget()
                .attachKeyFrame();
        scene.world().rotateSection(rotor1, 0, 360, 0, 150);
        scene.world().rotateSection(rotor2, 0, -360, 0, 150);
        scene.idle(150);

        scene.world().hideSection(util.select().position(repeater.west()), Direction.WEST);
        scene.world().rotateSection(rotor1, 0, 48, 0, 20);
        scene.world().rotateSection(rotor2, 0, -48, 0, 20);
        scene.idle(20);
        scene.world().setBlock(repeater.west(), Blocks.AIR.defaultBlockState(), false);
        scene.world().setBlock(repeater.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), false);
        scene.world().showSection(util.select().position(repeater.east()), Direction.WEST);
        scene.overlay().showText(110)
                .text("A signal on the − face turns it the other way. With signals on both, the difference counts")
                .pointAt(util.vector().centerOf(repeater.east()))
                .placeNearTarget()
                .attachKeyFrame();
        scene.world().rotateSection(rotor1, 0, 312, 0, 130);
        scene.world().rotateSection(rotor2, 0, -312, 0, 130);
        scene.idle(130);
        scene.markAsFinished();
    }

    // ------------------------------------------------------------------------------------------------------------

    public static void analogBearing(final SceneBuilder builder, final SceneBuildingUtil util) {
        final CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("analog_bearing", "Compact analog swivel bearing: an angle from redstone");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        final BlockPos bearing = util.grid().at(2, 1, 2);
        final BlockPos plate = bearing.above();
        final BlockPos westWire = bearing.west();
        final BlockPos eastWire = bearing.east();
        scene.world().showSection(util.select().position(bearing), Direction.DOWN);
        scene.idle(15);
        // (in the structure the plate and the rudder are one block higher)
        final ElementLink<WorldSectionElement> rudder = scene.world().showIndependentSection(
                util.select().fromTo(plate.above().north(2), plate.above(2)), Direction.DOWN);
        scene.world().moveSection(rudder, new Vec3(0, -1, 0), 0);
        scene.world().configureCenterOfRotation(rudder, util.vector().centerOf(plate.above()));
        scene.idle(15);
        scene.overlay().showText(90)
                .text("What is on this bearing turns with its plate, like on a swivel bearing. But it needs no cogwheel: redstone sets the angle")
                .pointAt(util.vector().blockSurface(bearing, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(100);

        scene.overlay().showText(100)
                .text("Two opposite faces read a signal, the ones with a gauge. Each also has two frequency slots of its own, like a redstone link")
                .pointAt(util.vector().blockSurface(bearing, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(110);

        scene.world().showSection(util.select().fromTo(westWire.west(), westWire), Direction.EAST);
        scene.world().showSection(util.select().fromTo(eastWire, eastWire.east()), Direction.WEST);
        scene.idle(15);
        // it assembles by itself: from now on the plate is a part of what turns
        scene.world().modifyBlock(bearing, state -> state.setValue(SwivelBearingBlock.ASSEMBLED, true), false);
        final ElementLink<WorldSectionElement> top = scene.world().showIndependentSectionImmediately(util.select().position(plate));
        scene.world().moveSection(top, new Vec3(0, -1, 0), 0);
        scene.world().configureCenterOfRotation(top, util.vector().centerOf(plate));
        scene.addInstruction(new FollowBearing(bearing, 460, List.of(rudder, top)));
        signal(scene, util, westWire, westWire.west(), 15);
        scene.overlay().showText(120)
                .text("It turns towards the face with the stronger signal and stays there as long as the signal does. A signal of 15 is 100% and gives the angle that is set, a weaker one less in proportion")
                .pointAt(util.vector().blockSurface(bearing, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(65);
        signal(scene, util, westWire, westWire.west(), 5);
        scene.idle(65);

        signal(scene, util, eastWire, eastWire.east(), 15);
        scene.overlay().showText(100)
                .text("With signals on both faces the difference counts: 15 against 5 turns it like a signal of 10")
                .pointAt(util.vector().centerOf(eastWire))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(110);

        signal(scene, util, westWire, westWire.west(), 15);
        scene.overlay().showText(80)
                .text("Equal signals, or none, bring the pointer on the plate back to the mark on the casing")
                .pointAt(util.vector().blockSurface(bearing, Direction.NORTH).add(0, 4 / 16.0, 0))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);

        scene.overlay().showText(90)
                .text("The other two faces have the settings: the angle at a difference of 100%, and how fast it turns")
                .pointAt(util.vector().blockSurface(bearing, Direction.NORTH))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(100);
        scene.markAsFinished();
    }

    /**
     * Keeps what stands on the plate of an analog bearing at the angle the bearing has in the scene.
     */
    private static final class FollowBearing extends TickingInstruction {
        private final BlockPos bearing;
        private final List<ElementLink<WorldSectionElement>> parts;

        private FollowBearing(final BlockPos bearing, final int ticks, final List<ElementLink<WorldSectionElement>> parts) {
            super(false, ticks);
            this.bearing = bearing;
            this.parts = parts;
        }

        @Override
        public void tick(final PonderScene scene) {
            super.tick(scene);
            if (scene.getWorld().getBlockEntity(this.bearing) instanceof final AnalogBearingBlockEntity analog) {
                for (final ElementLink<WorldSectionElement> part : this.parts) {
                    scene.resolveOptional(part).ifPresent(section -> section.setAnimatedRotation(new Vec3(0, analog.getAngle(), 0), false));
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * Turns an analog lever to a signal, which goes on to the wire next to it.
     */
    private static void signal(final CreateSceneBuilder scene, final SceneBuildingUtil util, final BlockPos wire, final BlockPos lever, final int strength) {
        scene.effects().indicateRedstone(lever);
        scene.world().modifyBlockEntityNBT(util.select().position(lever), AnalogLeverBlockEntity.class, tag -> tag.putInt("State", strength));
        scene.world().modifyBlock(wire, state -> state.setValue(RedStoneWireBlock.POWER, strength), false);
    }

    private static Selection blades(final SceneBuildingUtil util, final BlockPos mount, final int length) {
        Selection selection = null;
        for (final Direction side : SIDES) {
            final Selection blade = util.select().fromTo(mount.relative(side), mount.relative(side, length));
            selection = selection == null ? blade : selection.add(blade);
        }
        return selection;
    }

    /**
     * @param counterClockwise the leading edge of a rotor turning right-handed about +Y (else the other edge)
     */
    private static Selection connectors(final SceneBuildingUtil util, final BlockPos mount, final int length, final boolean counterClockwise) {
        Selection selection = null;
        for (final Direction side : SIDES) {
            final Selection connector = util.select().position(connectorPos(mount, side, length, counterClockwise));
            selection = selection == null ? connector : selection.add(connector);
        }
        return selection;
    }

    private static BlockPos connectorPos(final BlockPos mount, final Direction side, final int length, final boolean counterClockwise) {
        return mount.relative(side, length).relative(counterClockwise ? side.getCounterClockWise() : side.getClockWise());
    }

    /**
     * The links as lines: from the ball of every connector to the closest point of the ring.
     */
    private static void showLinks(final CreateSceneBuilder scene, final SceneBuildingUtil util, final BlockPos mount, final int length,
                                  final boolean counterClockwise, final BlockPos ring, final int duration) {
        final Vec3 center = util.vector().centerOf(ring);
        for (final Direction side : SIDES) {
            final Direction edge = counterClockwise ? side.getCounterClockWise() : side.getClockWise();
            final BlockPos connector = connectorPos(mount, side, length, counterClockwise);
            final double out = 0.5 - LinkConnectorBlockEntity.BALL_HEIGHT;
            final Vec3 ball = util.vector().centerOf(connector).subtract(edge.getStepX() * out, edge.getStepY() * out, edge.getStepZ() * out);
            final Vec3 flat = new Vec3(ball.x - center.x, 0, ball.z - center.z).normalize().scale(RingBlockEntity.RING_RADIUS);
            scene.overlay().showLine(PonderPalette.WHITE, ball, center.add(flat), duration);
        }
    }
}
