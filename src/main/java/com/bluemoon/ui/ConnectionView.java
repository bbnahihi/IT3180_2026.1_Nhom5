package com.bluemoon.ui;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;

final class ConnectionView extends VBox {
    ConnectionView(String title, String description, Runnable retry) {
        setAlignment(Pos.CENTER);
        setSpacing(14);
        getStyleClass().add("connection-view");
        Label brand = new Label("BlueMoon");
        brand.getStyleClass().add("brand-title");
        Label heading = new Label(title);
        heading.getStyleClass().add("page-title");
        getChildren().addAll(brand, heading);
        if (!description.isBlank()) {
            Label message = new Label(description);
            message.setMaxWidth(420);
            message.setWrapText(true);
            message.setTextAlignment(TextAlignment.CENTER);
            message.getStyleClass().add("page-subtitle");
            getChildren().add(message);
        }
        if (retry != null) {
            Button button = Ui.button("Kết nối lại", true);
            button.setOnAction(event -> {
                button.setDisable(true);
                retry.run();
            });
            getChildren().add(button);
        }
    }
}
