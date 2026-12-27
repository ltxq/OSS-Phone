package dev.ossphone.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The phone's body with each corner only once: a fifth of what its triangles would be with corners of their own. */
final class Welded {
   /** Where each corner is and where it looks to: x y z nx ny nz. */
   final float[] v;
   final PhoneModel.Part[] part;
   /** Three corners for each triangle. */
   final int[] order;

   private record Corner(PhoneModel.Part part, float x, float y, float z, float nx, float ny, float nz) {
   }

   /** @param all else without what only shows from behind */
   Welded(PhoneModel model, boolean all) {
      Map<Corner, Integer> seen = new HashMap<>();
      List<Corner> corners = new ArrayList<>();
      List<Integer> order = new ArrayList<>();
      for (PhoneModel.Part p : PhoneModel.Part.values()) {
         float[] m = !all && PhoneRenderer.backSide(p) ? null : model.mesh(p);
         for (int t = 0; m != null && t < m.length; t += 18) {
            triangle(p, m, t, t + 6, t + 12, seen, corners, order);
         }
      }

      for (PhoneModel.Face f : model.faces()) {
         if (all || !PhoneRenderer.backSide(f.part())) {
            triangle(f.part(), f.v(), 0, 6, 12, seen, corners, order);
            triangle(f.part(), f.v(), 0, 12, 18, seen, corners, order);
         }
      }

      this.v = new float[corners.size() * 6];
      this.part = new PhoneModel.Part[corners.size()];
      for (int i = 0; i < this.part.length; i++) {
         Corner c = corners.get(i);
         float[] one = {c.x, c.y, c.z, c.nx, c.ny, c.nz};
         System.arraycopy(one, 0, this.v, i * 6, 6);
         this.part[i] = c.part;
      }

      this.order = order.stream().mapToInt(Integer::intValue).toArray();
   }

   private static void triangle(PhoneModel.Part p, float[] m, int a, int b, int c, Map<Corner, Integer> seen, List<Corner> corners, List<Integer> order) {
      int[] at = new int[3];
      int[] from = {a, b, c};
      for (int k = 0; k < 3; k++) {
         int o = from[k];
         Corner q = new Corner(p, m[o], m[o + 1], m[o + 2], m[o + 3], m[o + 4], m[o + 5]);
         Integer i = seen.get(q);
         if (i == null) {
            i = corners.size();
            seen.put(q, i);
            corners.add(q);
         }

         at[k] = i;
      }

      if (at[0] != at[1] && at[1] != at[2] && at[0] != at[2]) {
         Arrays.stream(at).forEach(order::add);
      }
   }
}
