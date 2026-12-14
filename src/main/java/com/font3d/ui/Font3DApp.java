package com.font3d.ui;

import com.font3d.core.*;
import com.font3d.core.StyleEngine.FontStyle;
import com.font3d.core.StyleEngine.StyleParams;
import com.font3d.export.StlExporter;
import com.font3d.export.ThreeMfExporter;
import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.*;
import javafx.scene.transform.Rotate;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.locationtech.jts.geom.Geometry;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.util.List;

public class Font3DApp extends Application {

    private final FontOutlineService fontService = new FontOutlineService();
    private final StyleEngine styleEngine = new StyleEngine();

    private final Group modelGroup = new Group();
    private final Rotate rotateX = new Rotate(-55, Rotate.X_AXIS);
    private final Rotate rotateZ = new Rotate(15, Rotate.Z_AXIS);
    private final PerspectiveCamera camera = new PerspectiveCamera(true);

    private double mouseOldX, mouseOldY;
    private Font customFont = null;
    private List<MeshPart> currentParts = List.of();

    private TextField textInput;
    private ComboBox<String> fontBox;
    private ComboBox<FontStyle> styleBox;
    private Slider heightSlider, depthSlider, spacingSlider, tolSlider;
    private CheckBox keyringCheck;

    @Override
    public void start(Stage stage) {
        BorderPane root = new BorderPane();
        root.setLeft(buildSidebar(stage));
        root.setCenter(build3DViewport());

        rebuildModel();

        Scene scene = new Scene(root, 1200, 760);
        stage.setTitle("Font3D Studio");
        stage.setScene(scene);
        stage.show();
    }

    private VBox buildSidebar(Stage stage) {
        VBox box = new VBox(10);
        box.setPadding(new Insets(16));
        box.setPrefWidth(320);
        box.setStyle("-fx-background-color: #18181B;");

        textInput = new TextField("BRICK");
        textInput.textProperty().addListener((o, a, b) -> rebuildModel());

        String[] systemFonts = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        fontBox = new ComboBox<>();
        fontBox.getItems().addAll(systemFonts);
        fontBox.setValue(fontBox.getItems().contains("Impact") ? "Impact" : systemFonts[0]);
        fontBox.setMaxWidth(Double.MAX_VALUE);
        fontBox.valueProperty().addListener((o, a, b) -> { customFont = null; rebuildModel(); });

        Button loadFontBtn = new Button("Load Custom .TTF / .OTF...");
        loadFontBtn.setMaxWidth(Double.MAX_VALUE);
        loadFontBtn.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Fonts", "*.ttf", "*.otf"));
            File f = fc.showOpenDialog(stage);
            if (f != null) {
                try {
                    customFont = fontService.loadCustomFont(f, 24f);
                    rebuildModel();
                } catch (Exception ex) {
                    new Alert(Alert.AlertType.ERROR, "Font error: " + ex.getMessage()).show();
                }
            }
        });

        styleBox = new ComboBox<>();
        styleBox.getItems().addAll(FontStyle.values());
        styleBox.setValue(FontStyle.STUDDED_BRICK);
        styleBox.setMaxWidth(Double.MAX_VALUE);
        styleBox.valueProperty().addListener((o, a, b) -> rebuildModel());

        heightSlider = makeSlider(15, 80, 32);
        depthSlider = makeSlider(2, 25, 9.6);
        spacingSlider = makeSlider(-2, 10, 1.5);
        tolSlider = makeSlider(0.0, 0.3, 0.05);

        keyringCheck = new CheckBox("Add Keyring Loop");
        keyringCheck.setTextFill(Color.WHITE);
        keyringCheck.setSelected(true);
        keyringCheck.selectedProperty().addListener((o, a, b) -> rebuildModel());

        Button exportStl = new Button("Export .STL");
        exportStl.setMaxWidth(Double.MAX_VALUE);
        exportStl.setOnAction(e -> exportFile(stage, false));

        Button export3mf = new Button("Export Multi-Color .3MF");
        export3mf.setMaxWidth(Double.MAX_VALUE);
        export3mf.setStyle("-fx-background-color: #2563EB; -fx-text-fill: white; -fx-font-weight: bold;");
        export3mf.setOnAction(e -> exportFile(stage, true));

        box.getChildren().addAll(
                label("Text"), textInput,
                label("Font"), fontBox, loadFontBtn,
                label("3D Style"), styleBox,
                label("Letter Height (mm)"), heightSlider,
                label("Extrude Depth (mm)"), depthSlider,
                label("Letter Spacing (mm)"), spacingSlider,
                label("Brick Stud Clearance (mm)"), tolSlider,
                keyringCheck,
                new Separator(),
                exportStl, export3mf
        );
        return box;
    }

    private Pane build3DViewport() {
        Group root3D = new Group();
        modelGroup.getTransforms().addAll(rotateX, rotateZ);
        root3D.getChildren().add(modelGroup);

        AmbientLight ambient = new AmbientLight(Color.rgb(120, 120, 120));
        PointLight keyLight = new PointLight(Color.WHITE);
        keyLight.setTranslateX(150);
        keyLight.setTranslateY(-200);
        keyLight.setTranslateZ(-300);
        root3D.getChildren().addAll(ambient, keyLight);

        camera.setNearClip(0.1);
        camera.setFarClip(5000.0);
        camera.setTranslateZ(-180);

        SubScene sub = new SubScene(root3D, 880, 760, true, SceneAntialiasing.BALANCED);
        sub.setFill(Color.web("#0F172A"));
        sub.setCamera(camera);

        StackPane container = new StackPane(sub);
        sub.widthProperty().bind(container.widthProperty());
        sub.heightProperty().bind(container.heightProperty());

        sub.setOnMousePressed(e -> { mouseOldX = e.getSceneX(); mouseOldY = e.getSceneY(); });
        sub.setOnMouseDragged(e -> {
            rotateZ.setAngle(rotateZ.getAngle() + (e.getSceneX() - mouseOldX) * 0.5);
            rotateX.setAngle(rotateX.getAngle() - (e.getSceneY() - mouseOldY) * 0.5);
            mouseOldX = e.getSceneX();
            mouseOldY = e.getSceneY();
        });
        sub.setOnScroll(e -> camera.setTranslateZ(Math.min(-30, camera.getTranslateZ() + e.getDeltaY() * 0.5)));

        return container;
    }

    private void rebuildModel() {
        Font font = customFont != null ? customFont : new Font(fontBox.getValue(), Font.BOLD, 24);
        Geometry text2D = fontService.textToGeometry(
                textInput.getText(), font, heightSlider.getValue(), spacingSlider.getValue());

        StyleParams params = new StyleParams(
                styleBox.getValue(),
                depthSlider.getValue(),
                tolSlider.getValue(),
                keyringCheck.isSelected()
        );
        currentParts = styleEngine.generate(text2D, params);

        modelGroup.getChildren().clear();
        for (MeshPart part : currentParts) {
            modelGroup.getChildren().add(toMeshView(part));
        }
    }

    private MeshView toMeshView(MeshPart part) {
        TriangleMesh tm = new TriangleMesh();
        tm.getTexCoords().addAll(0, 0);

        for (MeshPart.Vec3 v : part.getVertices()) {
            tm.getPoints().addAll((float) v.x(), (float) -v.y(), (float) -v.z());
        }
        for (MeshPart.TriIndex t : part.getTriangles()) {
            tm.getFaces().addAll(t.v0(), 0, t.v1(), 0, t.v2(), 0);
        }

        MeshView mv = new MeshView(tm);
        PhongMaterial mat = new PhongMaterial(Color.web(part.getHexColor()));
        mat.setSpecularColor(Color.WHITE);
        mv.setMaterial(mat);
        mv.setCullFace(CullFace.NONE);
        return mv;
    }

    private void exportFile(Stage stage, boolean is3mf) {
        FileChooser fc = new FileChooser();
        fc.setInitialFileName(textInput.getText().replaceAll("\\W+", "_") + (is3mf ? ".3mf" : ".stl"));
        File f = fc.showSaveDialog(stage);
        if (f == null) return;
        try {
            if (is3mf) ThreeMfExporter.export(currentParts, f);
            else StlExporter.export(currentParts, f);
        } catch (Exception ex) {
            new Alert(Alert.AlertType.ERROR, "Export failed: " + ex.getMessage()).show();
        }
    }

    private Slider makeSlider(double min, double max, double val) {
        Slider s = new Slider(min, max, val);
        s.setShowTickLabels(true);
        s.valueProperty().addListener((o, a, b) -> rebuildModel());
        return s;
    }

    private Label label(String text) {
        Label l = new Label(text);
        l.setTextFill(Color.LIGHTGRAY);
        return l;
    }

    public static void main(String[] args) { launch(args); }
}
