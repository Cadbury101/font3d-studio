package com.font3d.core;

import org.locationtech.jts.algorithm.Orientation;
import org.locationtech.jts.geom.*;
import org.locationtech.jts.triangulate.polygon.ConstrainedDelaunayTriangulator;
import org.locationtech.jts.triangulate.tri.Tri;

import java.util.List;

public class MeshExtruder {

    public static MeshPart extrude(Geometry geom, double zMin, double zMax, String name, String hexColor) {
        MeshPart mesh = new MeshPart(name, hexColor);
        addTriangulatedCap(mesh, geom, zMax, true);
        addTriangulatedCap(mesh, geom, zMin, false);
        addSideWalls(mesh, geom, zMin, zMax);
        return mesh;
    }

    public static void addTriangulatedCap(MeshPart mesh, Geometry geom, double z, boolean faceUp) {
        if (geom == null || geom.isEmpty()) return;

        for (int i = 0; i < geom.getNumGeometries(); i++) {
            Geometry part = geom.getGeometryN(i);
            if (!(part instanceof Polygon poly) || poly.isEmpty()) continue;

            ConstrainedDelaunayTriangulator cdt = new ConstrainedDelaunayTriangulator(poly);
            List<Tri> tris = cdt.getTriangles();

            for (Tri tri : tris) {
                Coordinate c0 = tri.getCoordinate(0);
                Coordinate c1 = tri.getCoordinate(1);
                Coordinate c2 = tri.getCoordinate(2);

                boolean isCCW = Orientation.isCCW(new Coordinate[]{c0, c1, c2, c0});
                int i0 = mesh.addVertex(c0.x, c0.y, z);
                int i1 = mesh.addVertex(c1.x, c1.y, z);
                int i2 = mesh.addVertex(c2.x, c2.y, z);

                if ((faceUp && isCCW) || (!faceUp && !isCCW)) {
                    mesh.addTriangle(i0, i1, i2);
                } else {
                    mesh.addTriangle(i0, i2, i1);
                }
            }
        }
    }

    public static void addSideWalls(MeshPart mesh, Geometry geom, double zMin, double zMax) {
        if (geom == null || geom.isEmpty()) return;

        for (int i = 0; i < geom.getNumGeometries(); i++) {
            Geometry part = geom.getGeometryN(i);
            if (!(part instanceof Polygon poly) || poly.isEmpty()) continue;

            addRingWalls(mesh, poly.getExteriorRing().getCoordinates(), zMin, zMax, true);
            for (int h = 0; h < poly.getNumInteriorRing(); h++) {
                addRingWalls(mesh, poly.getInteriorRingN(h).getCoordinates(), zMin, zMax, false);
            }
        }
    }

    private static void addRingWalls(MeshPart mesh, Coordinate[] coords, double zMin, double zMax, boolean wantCCW) {
        if (coords.length < 4) return;
        boolean isCCW = Orientation.isCCW(coords);
        boolean reverse = (isCCW != wantCCW);

        int count = coords.length - 1;
        for (int i = 0; i < count; i++) {
            Coordinate a = reverse ? coords[count - i] : coords[i];
            Coordinate b = reverse ? coords[count - i - 1] : coords[i + 1];
            if (a.equals2D(b)) continue;

            int a0 = mesh.addVertex(a.x, a.y, zMin);
            int b0 = mesh.addVertex(b.x, b.y, zMin);
            int b1 = mesh.addVertex(b.x, b.y, zMax);
            int a1 = mesh.addVertex(a.x, a.y, zMax);

            mesh.addTriangle(a0, b0, b1);
            mesh.addTriangle(a0, b1, a1);
        }
    }
}
