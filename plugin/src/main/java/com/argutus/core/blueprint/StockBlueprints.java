package com.argutus.core.blueprint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The bundled stock blueprints, seeded into the library on first run.
 * Stock designs are authored by "stock", are PUBLIC, and never need a
 * faction approval (there is no author to protect or pay). The typed
 * ones carry the functional points their type requires, so they pass
 * the same capture validation player designs do.
 */
public final class StockBlueprints {

    private StockBlueprints() {
    }

    public static List<Blueprint> all() {
        return List.of(cottage(), schoolhouse(), jail());
    }

    /** A small GENERIC cottage: plank floor, log corners, plank walls and roof. */
    public static Blueprint cottage() {
        List<String> blocks = new ArrayList<>();
        shell(blocks, 5, 4, 5, "OAK_PLANKS", "OAK_LOG", "OAK_PLANKS", "OAK_PLANKS");
        Map<String, String> points = new LinkedHashMap<>();
        points.put("door", "2,1,0");
        return new Blueprint("stock-cottage", "Stock Cottage", Blueprint.STOCK_AUTHOR, "",
                "GENERIC", blocks, points, Sharing.PUBLIC, "Bundled stock design.");
    }

    /** A SCHOOL: stone-brick hall whose interior point is its classroom. */
    public static Blueprint schoolhouse() {
        List<String> blocks = new ArrayList<>();
        shell(blocks, 7, 5, 7, "STONE_BRICKS", "STONE_BRICKS", "OAK_PLANKS", "STONE_BRICKS");
        Map<String, String> points = new LinkedHashMap<>();
        points.put("classroom", "3,1,3");
        return new Blueprint("stock-schoolhouse", "Stock Schoolhouse", Blueprint.STOCK_AUTHOR, "",
                "SCHOOL", blocks, points, Sharing.PUBLIC, "Bundled stock design.");
    }

    /** A JAIL: stone-brick box with an iron-bar front, cells and a guard post. */
    public static Blueprint jail() {
        List<String> blocks = new ArrayList<>();
        shell(blocks, 7, 4, 7, "STONE_BRICKS", "STONE_BRICKS", "IRON_BARS", "STONE_BRICKS");
        Map<String, String> points = new LinkedHashMap<>();
        points.put("cells", "2,1,2");
        points.put("guard-post", "5,1,5");
        return new Blueprint("stock-jail", "Stock Jail", Blueprint.STOCK_AUTHOR, "",
                "JAIL", blocks, points, Sharing.PUBLIC, "Bundled stock design.");
    }

    /**
     * A hollow box shell: solid floor (y=0) and roof (y=h-1), walls on the
     * four sides between them, corners in their own material, and the
     * front wall (z=0) above the floor in the front material (a door or
     * bar front). Entries are emitted in "dx,dy,dz,MATERIAL" form.
     */
    private static void shell(List<String> blocks, int w, int h, int d,
                              String floor, String corner, String wall, String front) {
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                blocks.add(entry(x, 0, z, floor));
                blocks.add(entry(x, h - 1, z, floor));
            }
        }
        for (int y = 1; y < h - 1; y++) {
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    boolean edgeX = x == 0 || x == w - 1;
                    boolean edgeZ = z == 0 || z == d - 1;
                    if (!edgeX && !edgeZ) continue; // hollow interior
                    boolean isCorner = edgeX && edgeZ;
                    String material = isCorner ? corner : (z == 0 ? front : wall);
                    blocks.add(entry(x, y, z, material));
                }
            }
        }
    }

    private static String entry(int x, int y, int z, String material) {
        return x + "," + y + "," + z + "," + material;
    }
}
