package dev.wiremod.network;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class WireRouter {
   public static final double LIFT = 0.0625;
   /** Насколько штекер выступает из грани: отсюда начинается провод. */
   public static final double PLUG_DEPTH = 0.046875;
   public static final int SERVER_NODE_LIMIT = 12000;
   public static final int PREVIEW_NODE_LIMIT = 3000;
   private static final int MARGIN = 6;
   private static final double TURN_COST = 0.4;
   private static final double SIDE_SUPPORT_COST = 0.25;
   private static final double NO_SUPPORT_COST = 5.0;
   private static final double EPS = 1.0E-6;
   private static final Direction[] DIRECTIONS = Direction.values();
   private static final Direction[] HORIZONTAL = new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

   private WireRouter() {
   }

   public static WireRouter.Grid gridOf(final Level level) {
      return new WireRouter.Grid() {
         @Override
         public boolean free(BlockPos pos) {
            return level.isLoaded(pos) && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
         }

         @Override
         public boolean surface(BlockPos cell, Direction dir) {
            BlockPos p = cell.relative(dir);
            if (!level.isLoaded(p)) {
               return false;
            } else {
               BlockState state = level.getBlockState(p);
               return state.isFaceSturdy(level, p, dir.getOpposite());
            }
         }
      };
   }

   public static Vec3 snap(Vec3 v) {
      double u = 32.0;
      return new Vec3((double)Math.round(v.x * u) / u, (double)Math.round(v.y * u) / u, (double)Math.round(v.z * u) / u);
   }

   public static List<Vec3> build(
      Level level, BlockPos srcHost, Direction srcFace, List<WireRouter.Anchor> waypoints, BlockPos dstHost, Direction dstFace, boolean laid, int nodeLimit
   ) {
      return build(gridOf(level), WireRouter.Anchor.ofFace(srcHost, srcFace), waypoints, WireRouter.Anchor.ofFace(dstHost, dstFace), laid, nodeLimit);
   }

   public static List<Vec3> build(Level level, WireRouter.Anchor start, List<WireRouter.Anchor> waypoints, WireRouter.Anchor end, boolean laid, int nodeLimit) {
      return build(gridOf(level), start, waypoints, end, laid, nodeLimit);
   }

   public static List<Vec3> build(
      WireRouter.Grid level, WireRouter.Anchor start, List<WireRouter.Anchor> waypoints, WireRouter.Anchor end, boolean laid, int nodeLimit
   ) {
      List<WireRouter.Anchor> chain = new ArrayList<>(waypoints.size() + 2);
      chain.add(start);
      chain.addAll(waypoints);
      chain.add(end);
      List<Vec3> points = new ArrayList<>();
      points.add(chain.get(0).point());

      for (int i = 0; i + 1 < chain.size(); i++) {
         if (laid) {
            points.addAll(route(level, chain.get(i), chain.get(i + 1), nodeLimit));
         }

         points.add(chain.get(i + 1).point());
      }

      if (laid) {
         simplify(points);
      }

      return new ArrayList<>(points.subList(1, points.size() - 1));
   }

   public static double length(Vec3 from, List<Vec3> points, Vec3 to) {
      double sum = 0.0;
      Vec3 prev = from;

      for (Vec3 p : points) {
         sum += prev.distanceTo(p);
         prev = p;
      }

      return sum + prev.distanceTo(to);
   }

   public static List<Vec3> route(WireRouter.Grid level, WireRouter.Anchor from, WireRouter.Anchor to, int nodeLimit) {
      List<Vec3> out = new ArrayList<>();
      List<BlockPos> cells = findCells(level, from.cell(), to.cell(), nodeLimit);
      if (cells == null) {
         manhattan(from.point(), to.point(), out);
         return out;
      } else {
         Vec3 prev = from.point();
         Direction prevSupport = from.support();
         int first = from.onPlug() ? 0 : 1;
         int last = to.onPlug() ? cells.size() - 1 : cells.size() - 2;

         for (int i = first; i <= last; i++) {
            BlockPos cell = cells.get(i);
            Direction support = chooseSupport(level, cell, prevSupport);
            if (support == null) {
               support = prevSupport;
            }

            Vec3 p = pointIn(cell, support);
            appendWithCorners(out, prev, prevSupport, p, support);
            prev = p;
            prevSupport = support;
         }

         appendWithCorners(out, prev, prevSupport, to.point(), to.support());
         if (!out.isEmpty() && same(out.get(out.size() - 1), to.point())) {
            out.remove(out.size() - 1);
         }

         return out;
      }
   }

   @Nullable
   static List<BlockPos> findCells(WireRouter.Grid level, BlockPos start, BlockPos goal, int nodeLimit) {
      if (start.equals(goal)) {
         return List.of(start);
      } else {
         int minX = Math.min(start.getX(), goal.getX()) - 6;
         int minY = Math.min(start.getY(), goal.getY()) - 6;
         int minZ = Math.min(start.getZ(), goal.getZ()) - 6;
         int maxX = Math.max(start.getX(), goal.getX()) + 6;
         int maxY = Math.max(start.getY(), goal.getY()) + 6;
         int maxZ = Math.max(start.getZ(), goal.getZ()) + 6;
         Long2ObjectOpenHashMap<WireRouter.Node>[] nodes = new Long2ObjectOpenHashMap[DIRECTIONS.length + 1];

         for (int i = 0; i < nodes.length; i++) {
            nodes[i] = new Long2ObjectOpenHashMap();
         }

         Long2ByteOpenHashMap passCache = new Long2ByteOpenHashMap();
         Long2DoubleOpenHashMap supportCache = new Long2DoubleOpenHashMap();
         PriorityQueue<WireRouter.Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
         WireRouter.Node first = new WireRouter.Node(start, null, null, 0.0, heuristic(start, goal));
         nodes[DIRECTIONS.length].put(start.asLong(), first);
         open.add(first);
         int expanded = 0;

         while (!open.isEmpty()) {
            WireRouter.Node n = open.poll();
            if (!n.closed) {
               n.closed = true;
               if (n.pos.equals(goal)) {
                  List<BlockPos> path = new ArrayList<>();

                  for (WireRouter.Node k = n; k != null; k = k.parent) {
                     path.add(k.pos);
                  }

                  Collections.reverse(path);
                  return path;
               }

               if (++expanded > nodeLimit) {
                  return null;
               }

               for (Direction d : DIRECTIONS) {
                  BlockPos np = n.pos.relative(d);
                  if (np.getX() >= minX && np.getY() >= minY && np.getZ() >= minZ && np.getX() <= maxX && np.getY() <= maxY && np.getZ() <= maxZ) {
                     boolean isGoal = np.equals(goal);
                     if (isGoal || passable(level, np, passCache)) {
                        double cost = 1.0 + supportCache.computeIfAbsent(np.asLong(), k -> supportCost(level, np));
                        if (n.dir != null && n.dir != d) {
                           cost += 0.4;
                        }

                        double g = n.g + cost;
                        long key = np.asLong();
                        Long2ObjectOpenHashMap<WireRouter.Node> byDir = nodes[d.ordinal()];
                        WireRouter.Node m = (WireRouter.Node)byDir.get(key);
                        if (m == null || !m.closed && !(g >= m.g)) {
                           WireRouter.Node next = new WireRouter.Node(np, n, d, g, g + heuristic(np, goal));
                           byDir.put(key, next);
                           open.add(next);
                        }
                     }
                  }
               }
            }
         }

         return null;
      }
   }

   private static double heuristic(BlockPos a, BlockPos b) {
      return (double)a.distManhattan(b);
   }

   private static boolean passable(WireRouter.Grid level, BlockPos pos, Long2ByteOpenHashMap cache) {
      long key = pos.asLong();
      byte v = cache.getOrDefault(key, (byte)-1);
      if (v >= 0) {
         return v == 1;
      } else {
         boolean free = level.free(pos);
         cache.put(key, (byte)(free ? 1 : 0));
         return free;
      }
   }

   private static double supportCost(WireRouter.Grid level, BlockPos cell) {
      if (isSurface(level, cell, Direction.DOWN)) {
         return 0.0;
      } else {
         for (Direction d : HORIZONTAL) {
            if (isSurface(level, cell, d)) {
               return 0.25;
            }
         }

         return isSurface(level, cell, Direction.UP) ? 0.25 : 5.0;
      }
   }

   private static boolean isSurface(WireRouter.Grid level, BlockPos cell, Direction dir) {
      return level.surface(cell, dir);
   }

   @Nullable
   private static Direction chooseSupport(WireRouter.Grid level, BlockPos cell, @Nullable Direction prev) {
      if (prev != null && isSurface(level, cell, prev)) {
         return prev;
      } else if (isSurface(level, cell, Direction.DOWN)) {
         return Direction.DOWN;
      } else {
         for (Direction d : HORIZONTAL) {
            if (isSurface(level, cell, d)) {
               return d;
            }
         }

         return isSurface(level, cell, Direction.UP) ? Direction.UP : null;
      }
   }

   private static Vec3 pointIn(BlockPos cell, @Nullable Direction support) {
      Vec3 c = Vec3.atCenterOf(cell);
      return support == null ? c : c.add(normal(support).scale(0.4375));
   }

   private static void appendWithCorners(List<Vec3> out, Vec3 p, @Nullable Direction sp, Vec3 q, @Nullable Direction sq) {
      if (axesDiffer(p, q) > 1 && sq != null) {
         Vec3 m = with(p, sq.getAxis(), get(q, sq.getAxis()));
         if (!same(m, p) && axesDiffer(m, q) <= 1) {
            out.add(m);
            out.add(q);
            return;
         }
      }

      if (axesDiffer(p, q) <= 1) {
         out.add(q);
      } else {
         Axis last = sp == null ? Axis.Y : sp.getAxis();
         Vec3 cur = p;

         for (Axis a : Axis.values()) {
            if (a != last && Math.abs(get(cur, a) - get(q, a)) > 1.0E-6) {
               cur = with(cur, a, get(q, a));
               out.add(cur);
            }
         }

         if (!same(cur, q)) {
            out.add(q);
         }
      }
   }

   private static void manhattan(Vec3 p, Vec3 q, List<Vec3> out) {
      Vec3 cur = p;

      for (Axis a : new Axis[]{Axis.X, Axis.Z, Axis.Y}) {
         if (Math.abs(get(cur, a) - get(q, a)) > 1.0E-6) {
            cur = with(cur, a, get(q, a));
            if (!same(cur, q)) {
               out.add(cur);
            }
         }
      }
   }

   static void simplify(List<Vec3> pts) {
      for (int i = pts.size() - 2; i >= 1; i--) {
         Vec3 a = pts.get(i - 1);
         Vec3 b = pts.get(i);
         Vec3 c = pts.get(i + 1);
         if (!same(a, b) && !same(b, c)) {
            Vec3 ab = b.subtract(a).normalize();
            Vec3 bc = c.subtract(b).normalize();
            if (ab.dot(bc) > 0.999999999) {
               pts.remove(i);
            }
         } else {
            pts.remove(i);
         }
      }
   }

   private static Vec3 normal(Direction d) {
      return new Vec3((double)d.getStepX(), (double)d.getStepY(), (double)d.getStepZ());
   }

   private static int axesDiffer(Vec3 a, Vec3 b) {
      int n = 0;
      if (Math.abs(a.x - b.x) > 1.0E-6) {
         n++;
      }

      if (Math.abs(a.y - b.y) > 1.0E-6) {
         n++;
      }

      if (Math.abs(a.z - b.z) > 1.0E-6) {
         n++;
      }

      return n;
   }

   private static boolean same(Vec3 a, Vec3 b) {
      return axesDiffer(a, b) == 0;
   }

   private static double get(Vec3 v, Axis axis) {
      return axis.choose(v.x, v.y, v.z);
   }

   private static Vec3 with(Vec3 v, Axis axis, double value) {
      return switch (axis) {
         case X -> new Vec3(value, v.y, v.z);
         case Y -> new Vec3(v.x, value, v.z);
         case Z -> new Vec3(v.x, v.y, value);
         default -> throw new MatchException(null, null);
      };
   }

   public static record Anchor(Vec3 point, BlockPos cell, @Nullable Direction support, boolean onPlug) {
      public static WireRouter.Anchor ofFace(BlockPos host, Direction face) {
         Vec3 p = Vec3.atCenterOf(host).add(WireRouter.normal(face).scale(0.5 + WireRouter.PLUG_DEPTH));
         return new WireRouter.Anchor(p, host.relative(face), face.getOpposite(), true);
      }

      public static WireRouter.Anchor ofClick(Vec3 hit, Direction face) {
         Vec3 p = WireRouter.snap(hit).add(WireRouter.normal(face).scale(0.0625));
         return new WireRouter.Anchor(p, BlockPos.containing(p), face.getOpposite(), false);
      }
   }

   public interface Grid {
      boolean free(BlockPos var1);

      boolean surface(BlockPos var1, Direction var2);
   }

   private static final class Node {
      final BlockPos pos;
      final WireRouter.Node parent;
      final Direction dir;
      final double g;
      final double f;
      boolean closed;

      Node(BlockPos pos, WireRouter.Node parent, Direction dir, double g, double f) {
         this.pos = pos;
         this.parent = parent;
         this.dir = dir;
         this.g = g;
         this.f = f;
      }
   }
}
