package com.argutus.core.blueprint;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * One saved building design in the blueprint library.
 *
 * The block map uses the house template idiom: one string per block,
 * "dx,dy,dz,MATERIAL", with coordinates relative to the design's minimum
 * corner. Functional points map a point name to the same relative
 * "dx,dy,dz" form (e.g. "cells" -> "2,1,2" in a prison design).
 *
 * Palette, bill of materials and footprint are DERIVED from the block
 * map (see {@link BlueprintMath}); they are never stored separately, so
 * they can never disagree with the design. The checksum (also derived)
 * covers the design AND its authorship: editing the author field - or
 * any block - changes it, which is what makes the authorship seal and
 * the approval-staleness rule work.
 */
public final class Blueprint {

    /** Author name carried by the bundled stock blueprints. */
    public static final String STOCK_AUTHOR = "stock";

    private final String id;
    private final String name;
    private final String authorName;
    private final String authorUuid;
    private final String buildingType;
    private final List<String> blockMap;
    private final Map<String, String> functionalPoints;
    private Sharing sharing;
    private String note;

    public Blueprint(String id, String name, String authorName, String authorUuid,
                     String buildingType, List<String> blockMap,
                     Map<String, String> functionalPoints, Sharing sharing, String note) {
        this.id = id;
        this.name = name;
        this.authorName = authorName;
        this.authorUuid = authorUuid == null ? "" : authorUuid;
        this.buildingType = buildingType == null ? "GENERIC" : buildingType.toUpperCase();
        this.blockMap = List.copyOf(blockMap);
        this.functionalPoints = Map.copyOf(new TreeMap<>(functionalPoints));
        this.sharing = sharing == null ? Sharing.PRIVATE : sharing;
        this.note = note;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String authorName() {
        return authorName;
    }

    /** Author UUID as a string; empty for stock blueprints. */
    public String authorUuid() {
        return authorUuid;
    }

    public String buildingType() {
        return buildingType;
    }

    public List<String> blockMap() {
        return blockMap;
    }

    public Map<String, String> functionalPoints() {
        return functionalPoints;
    }

    public Sharing sharing() {
        return sharing;
    }

    public void setSharing(Sharing sharing) {
        this.sharing = sharing;
    }

    /** Free-text note (e.g. why a typed capture was downgraded); may be null. */
    public String note() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    /** Stock blueprints are seeded by the plugin and authored by "stock". */
    public boolean isStock() {
        return STOCK_AUTHOR.equals(authorName);
    }

    /** Distinct materials used by the design, derived from the block map. */
    public List<String> palette() {
        return BlueprintMath.palette(blockMap);
    }

    /** Material -> block count, derived from the block map. */
    public Map<String, Integer> billOfMaterials() {
        return BlueprintMath.billOfMaterials(blockMap);
    }

    /** {width, depth, height} of the design's bounding box. */
    public int[] footprint() {
        return BlueprintMath.footprint(blockMap);
    }

    /** SHA-256 authorship/design seal; see {@link BlueprintMath#checksum}. */
    public String checksum() {
        return BlueprintMath.checksum(this);
    }

    /** A copy of this design under a different building type, with a note. */
    public Blueprint withType(String newType, String newNote) {
        Blueprint copy = new Blueprint(id, name, authorName, authorUuid, newType,
                blockMap, functionalPoints, sharing, newNote);
        return copy;
    }
}
