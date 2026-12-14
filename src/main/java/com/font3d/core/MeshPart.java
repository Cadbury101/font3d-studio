package com.font3d.core;

import java.util.ArrayList;
import java.util.List;

public class MeshPart {
    public record Vec3(double x, double y, double z) {}
    public record TriIndex(int v0, int v1, int v2) {}

    private final String name;
    private final String hexColor;
    private final List<Vec3> vertices = new ArrayList<>();
    private final List<TriIndex> triangles = new ArrayList<>();

    public MeshPart(String name, String hexColor) {
        this.name = name;
        this.hexColor = hexColor;
    }

    public int addVertex(double x, double y, double z) {
        vertices.add(new Vec3(x, y, z));
        return vertices.size() - 1;
    }

    public void addTriangle(int v0, int v1, int v2) {
        triangles.add(new TriIndex(v0, v1, v2));
    }

    public String getName() { return name; }
    public String getHexColor() { return hexColor; }
    public List<Vec3> getVertices() { return vertices; }
    public List<TriIndex> getTriangles() { return triangles; }
}
