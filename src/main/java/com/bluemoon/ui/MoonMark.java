package com.bluemoon.ui;

import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

final class MoonMark extends ImageView {
    static final Image TILE = load("tile");
    private static final Image ON_DARK = load("on-dark");

    MoonMark() {
        this(false);
    }

    MoonMark(boolean darkBackground) {
        this(darkBackground ? ON_DARK : TILE, 36);
    }

    MoonMark(Image image, double size) {
        super(image);
        setFitWidth(size);
        setFitHeight(size);
        setPreserveRatio(true);
        setMouseTransparent(true);
    }

    private static Image load(String variant) {
        return new Image(MoonMark.class.getResource("/ui/brand/bluemoon-mark-" + variant + ".png").toExternalForm());
    }
}
