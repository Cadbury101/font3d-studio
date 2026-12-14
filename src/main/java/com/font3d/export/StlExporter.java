package com.font3d.export;

import com.font3d.core.MeshPart;
import com.font3d.core.MeshPart.TriIndex;
import com.font3d.core.MeshPart.Vec3;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class StlExporter {

    public static void export(List<MeshPart> parts, File outFile) throws Exception {
        int totalTris = parts.stream().mapToInt(p -> p.getTriangles().size()).sum();

        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(outFile)))) {
            byte[] header = new byte[80];
            byte[] title = "Font3D Studio Binary STL".getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(title, 0, header, 0, Math.min(title.length, 80));
            out.write(header);

            ByteBuffer buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
            buf.putInt(totalTris);
            out.write(buf.array());

            ByteBuffer triBuf = ByteBuffer.allocate(50).order(ByteOrder.LITTLE_ENDIAN);
            for (MeshPart part : parts) {
                List<Vec3> verts = part.getVertices();
                for (TriIndex t : part.getTriangles()) {
                    Vec3 v0 = verts.get(t.v0());
                    Vec3 v1 = verts.get(t.v1());
                    Vec3 v2 = verts.get(t.v2());
                    Vec3 n = normal(v0, v1, v2);

                    triBuf.clear();
                    triBuf.putFloat((float) n.x()).putFloat((float) n.y()).putFloat((float) n.z());
                    triBuf.putFloat((float) v0.x()).putFloat((float) v0.y()).putFloat((float) v0.z());
                    triBuf.putFloat((float) v1.x()).putFloat((float) v1.y()).putFloat((float) v1.z());
                    triBuf.putFloat((float) v2.x()).putFloat((float) v2.y()).putFloat((float) v2.z());
                    triBuf.putShort((short) 0);
                    out.write(triBuf.array());
                }
            }
        }
    }

    private static Vec3 normal(Vec3 a, Vec3 b, Vec3 c) {
        double ux = b.x() - a.x(), uy = b.y() - a.y(), uz = b.z() - a.z();
        double vx = c.x() - a.x(), vy = c.y() - a.y(), vz = c.z() - a.z();
        double nx = uy * vz - uz * vy;
        double ny = uz * vx - ux * vz;
        double nz = ux * vy - uy * vx;
        double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
        return len > 1e-12 ? new Vec3(nx / len, ny / len, nz / len) : new Vec3(0, 0, 1);
    }
}
