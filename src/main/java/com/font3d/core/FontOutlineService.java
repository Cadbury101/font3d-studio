package com.font3d.core;

import org.locationtech.jts.geom.*;
import org.locationtech.jts.geom.util.GeometryFixer;

import java.awt.Font;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.FlatteningPathIterator;
import java.awt.geom.PathIterator;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class FontOutlineService {
    private static final GeometryFactory GF = new GeometryFactory();

    public Font loadCustomFont(File ttfOrOtfFile, float pointSize) throws Exception {
        return Font.createFont(Font.TRUETYPE_FONT, ttfOrOtfFile).deriveFont(pointSize);
    }

    public Geometry textToGeometry(String text, Font font, double targetHeightMm, double letterSpacingMm) {
        if (text == null || text.isBlank()) return GF.createPolygon();

        Font hiResFont = font.deriveFont(1000f);
        FontRenderContext frc = new FontRenderContext(new AffineTransform(), true, true);
        double scale = targetHeightMm / 720.0;

        Geometry combined = GF.createPolygon();
        double cursorX = 0.0;

        for (int i = 0; i < text.length(); i++) {
            String ch = text.substring(i, i + 1);
            GlyphVector gv = hiResFont.createGlyphVector(frc, ch);
            double advance = gv.getGlyphMetrics(0).getAdvanceX() * scale;

            if (!ch.isBlank()) {
                Shape outline = gv.getOutline();
                Area cleaned = new Area(outline);
                Geometry glyphGeom = areaToJts(cleaned, scale, cursorX);
                if (!glyphGeom.isEmpty()) {
                    combined = combined.union(glyphGeom);
                }
            }
            cursorX += advance + letterSpacingMm;
        }

        Envelope env = combined.getEnvelopeInternal();
        if (!env.isNull()) {
            double shiftX = -(env.getMinX() + env.getMaxX()) / 2.0;
            double shiftY = -(env.getMinY() + env.getMaxY()) / 2.0;
            combined = translate(combined, shiftX, shiftY);
        }
        return GeometryFixer.fix(combined);
    }

    private Geometry areaToJts(Area area, double scale, double offsetX) {
        PathIterator it = new FlatteningPathIterator(area.getPathIterator(null), 1.5);
        double[] coords = new double[6];
        List<Coordinate> currentRing = new ArrayList<>();
        List<Geometry> ringPolygons = new ArrayList<>();

        while (!it.isDone()) {
            int type = it.currentSegment(coords);
            switch (type) {
                case PathIterator.SEG_MOVETO -> {
                    currentRing = new ArrayList<>();
                    currentRing.add(new Coordinate(coords[0] * scale + offsetX, -coords[1] * scale));
                }
                case PathIterator.SEG_LINETO -> {
                    currentRing.add(new Coordinate(coords[0] * scale + offsetX, -coords[1] * scale));
                }
                case PathIterator.SEG_CLOSE -> {
                    if (currentRing.size() >= 3) {
                        if (!currentRing.get(0).equals2D(currentRing.get(currentRing.size() - 1))) {
                            currentRing.add(currentRing.get(0));
                        }
                        if (currentRing.size() >= 4) {
                            LinearRing ring = GF.createLinearRing(currentRing.toArray(Coordinate[]::new));
                            Geometry poly = GeometryFixer.fix(GF.createPolygon(ring));
                            if (!poly.isEmpty() && poly.getArea() > 1e-4) {
                                ringPolygons.add(poly);
                            }
                        }
                    }
                    currentRing.clear();
                }
            }
            it.next();
        }

        Geometry result = GF.createPolygon();
        for (Geometry poly : ringPolygons) {
            result = result.symDifference(poly);
        }
        return GeometryFixer.fix(result);
    }

    private Geometry translate(Geometry geom, double dx, double dy) {
        Geometry copy = geom.copy();
        copy.apply((CoordinateFilter) c -> { c.x += dx; c.y += dy; });
        copy.geometryChanged();
        return copy;
    }
}
