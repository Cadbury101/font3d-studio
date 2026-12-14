package com.font3d.export;

import com.font3d.core.MeshPart;
import com.font3d.core.MeshPart.TriIndex;
import com.font3d.core.MeshPart.Vec3;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ThreeMfExporter {

    public static void export(List<MeshPart> parts, File outFile) throws Exception {
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(outFile))) {
            writeEntry(zip, "[Content_Types].xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="model" ContentType="application/vnd.ms-package.3dmanufacturing-3dmodel+xml"/>
                </Types>
                """);

            writeEntry(zip, "_rels/.rels", """
                <?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Target="/3D/3dmodel.model" Id="rel0" Type="http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel"/>
                </Relationships>
                """);

            writeEntry(zip, "3D/3dmodel.model", buildModelXml(parts));
        }
    }

    private static String buildModelXml(List<MeshPart> parts) {
        StringBuilder sb = new StringBuilder();
        sb.append("""
            <?xml version="1.0" encoding="UTF-8"?>
            <model unit="millimeter" xml:lang="en-US" xmlns="http://schemas.microsoft.com/3dmanufacturing/core/2015/02">
              <resources>
                <basematerials id="1">
            """);

        for (MeshPart p : parts) {
            sb.append(String.format("      <base name=\"%s\" displaycolor=\"%sFF\"/>%n",
                    p.getName(), p.getHexColor()));
        }
        sb.append("    </basematerials>\n");

        for (int i = 0; i < parts.size(); i++) {
            MeshPart p = parts.get(i);
            int objId = i + 2;
            sb.append(String.format("    <object id=\"%d\" name=\"%s\" type=\"model\" pid=\"1\" pindex=\"%d\">\n      <mesh>\n        <vertices>\n",
                    objId, p.getName(), i));
            for (Vec3 v : p.getVertices()) {
                sb.append(String.format(Locale.US, "          <vertex x=\"%.4f\" y=\"%.4f\" z=\"%.4f\"/>\n", v.x(), v.y(), v.z()));
            }
            sb.append("        </vertices>\n        <triangles>\n");
            for (TriIndex t : p.getTriangles()) {
                sb.append(String.format("          <triangle v1=\"%d\" v2=\"%d\" v3=\"%d\"/>\n", t.v0(), t.v1(), t.v2()));
            }
            sb.append("        </triangles>\n      </mesh>\n    </object>\n");
        }

        sb.append("  </resources>\n  <build>\n");
        for (int i = 0; i < parts.size(); i++) {
            sb.append(String.format("    <item objectid=\"%d\"/>\n", i + 2));
        }
        sb.append("  </build>\n</model>\n");
        return sb.toString();
    }

    private static void writeEntry(ZipOutputStream zip, String path, String content) throws Exception {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
