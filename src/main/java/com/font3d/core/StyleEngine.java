package com.font3d.core;

import org.locationtech.jts.geom.*;
import org.locationtech.jts.geom.util.GeometryFixer;
import org.locationtech.jts.util.GeometricShapeFactory;

import java.util.ArrayList;
import java.util.List;

public class StyleEngine {

    public enum FontStyle {
        STANDARD("Standard 3D Extrude"),
        STUDDED_BRICK("Interlocking Brick (Studded)"),
        KEYCHAIN("Keychain / Multi-Color Plate"),
        NEON_CHANNEL("Neon LED Sign Channel");

        private final String label;
        FontStyle(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public record StyleParams(
            FontStyle style,
            double depthMm,
            double studToleranceMm,
            boolean addKeyringHole
    ) {}

    private static final GeometryFactory GF = new GeometryFactory();

    public List<MeshPart> generate(Geometry text2D, StyleParams params) {
        if (text2D == null || text2D.isEmpty()) return List.of();

        return switch (params.style()) {
            case STANDARD -> List.of(MeshExtruder.extrude(text2D, 0, params.depthMm(), "Text", "#3B82F6"));
            case STUDDED_BRICK -> List.of(buildStuddedBrick(text2D, params.depthMm(), params.studToleranceMm()));
            case KEYCHAIN -> buildKeychain(text2D, params.depthMm(), params.addKeyringHole());
            case NEON_CHANNEL -> List.of(buildNeonChannel(text2D, params.depthMm()));
        };
    }

    private MeshPart buildStuddedBrick(Geometry text2D, double baseHeightMm, double toleranceMm) {
        double pitch = 8.0;
        double studDiameter = Math.max(2.0, 4.8 - toleranceMm);
        double studHeight = 1.7;

        Envelope env = text2D.getEnvelopeInternal();
        List<Geometry> studs = new ArrayList<>();

        double startX = Math.floor(env.getMinX() / pitch) * pitch;
        double startY = Math.floor(env.getMinY() / pitch) * pitch;

        for (double x = startX; x <= env.getMaxX(); x += pitch) {
            for (double y = startY; y <= env.getMaxY(); y += pitch) {
                Geometry stud = makeCircle(x, y, studDiameter, 24);
                if (text2D.covers(stud)) {
                    studs.add(stud);
                }
            }
        }

        if (studs.isEmpty()) {
            return MeshExtruder.extrude(text2D, 0, baseHeightMm, "BrickText", "#E11D48");
        }

        Geometry allStuds = GeometryFixer.fix(GF.buildGeometry(studs).union());
        Geometry topDeckWithHoles = GeometryFixer.fix(text2D.difference(allStuds));

        MeshPart part = new MeshPart("BrickText", "#E11D48");
        MeshExtruder.addTriangulatedCap(part, text2D, 0, false);
        MeshExtruder.addSideWalls(part, text2D, 0, baseHeightMm);
        MeshExtruder.addTriangulatedCap(part, topDeckWithHoles, baseHeightMm, true);
        MeshExtruder.addSideWalls(part, allStuds, baseHeightMm, baseHeightMm + studHeight);
        MeshExtruder.addTriangulatedCap(part, allStuds, baseHeightMm + studHeight, true);
        return part;
    }

    private List<MeshPart> buildKeychain(Geometry text2D, double letterHeightMm, boolean addRing) {
        double baseThickness = 3.0;
        Geometry backing = text2D.buffer(3.5, 16);

        if (addRing) {
            Envelope env = backing.getEnvelopeInternal();
            double ringX = env.getMinX() - 2.0;
            double ringY = (env.getMinY() + env.getMaxY()) / 2.0;
            Geometry outerTab = makeCircle(ringX, ringY, 10.0, 28);
            Geometry hole = makeCircle(ringX, ringY, 4.5, 24);
            backing = backing.union(outerTab).difference(hole);
        }

        backing = GeometryFixer.fix(backing);
        MeshPart basePart = MeshExtruder.extrude(backing, 0, baseThickness, "KeychainBase", "#1E293B");
        MeshPart textPart = MeshExtruder.extrude(text2D, baseThickness, baseThickness + letterHeightMm, "KeychainText", "#FACC15");
        return List.of(basePart, textPart);
    }

    private MeshPart buildNeonChannel(Geometry text2D, double wallHeightMm) {
        double baseThickness = 2.0;
        Geometry outer = GeometryFixer.fix(text2D.buffer(4.0, 12));
        Geometry innerChannel = GeometryFixer.fix(text2D.buffer(1.5, 12));
        Geometry walls2D = GeometryFixer.fix(outer.difference(innerChannel));

        MeshPart part = new MeshPart("NeonChannel", "#EC4899");
        MeshExtruder.addTriangulatedCap(part, outer, 0, false);
        MeshExtruder.addSideWalls(part, outer, 0, baseThickness);
        MeshExtruder.addTriangulatedCap(part, innerChannel, baseThickness, true);
        MeshExtruder.addSideWalls(part, walls2D, baseThickness, baseThickness + wallHeightMm);
        MeshExtruder.addTriangulatedCap(part, walls2D, baseThickness + wallHeightMm, true);
        return part;
    }

    private Geometry makeCircle(double cx, double cy, double diameter, int points) {
        GeometricShapeFactory gsf = new GeometricShapeFactory(GF);
        gsf.setCentre(new Coordinate(cx, cy));
        gsf.setSize(diameter);
        gsf.setNumPoints(points);
        return gsf.createCircle();
    }
}
