package com.bluemoon.ui;

import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.List;

/** For complete in-memory results. TableView items contain only the current page. */
final class PagedTable<T> extends TableView<T> {
    final ResultPager pager;
    private final int pageSize;
    private List<T> source = List.of();
    private List<T> sorted = List.of();
    private final ObservableList<T> selected = FXCollections.observableArrayList();
    private boolean changingPage;

    PagedTable() {
        this(ResultPager.SIZE);
    }

    PagedTable(int pageSize) {
        Ui.styleTable(this);
        this.pageSize = pageSize;
        pager = new ResultPager(this::show, pageSize);
        pager.show(0, 0);
        pager.disableProperty().bind(disabledProperty());
        // Replace the page before JavaFX snapshots selection indices for its in-place sort.
        setOnSort(event -> {
            event.consume();
            sorted = getComparator() == null ? source : source.stream().sorted(getComparator()).toList();
            var model = getSelectionModel();
            T current = model != null && model.getSelectionMode() == SelectionMode.SINGLE ? model.getSelectedItem() : null;
            show(0);
            if (current != null && getItems().contains(current)) model.select(current);
        });
    }

    VBox inDialog(double height) {
        var box = new VBox(this, pager);
        box.setPrefHeight(height);
        VBox.setVgrow(this, Priority.ALWAYS);
        return box;
    }

    void setRows(List<T> rows) {
        source = List.copyOf(rows);
        selected.clear();
        if (getSelectionModel() != null) getSelectionModel().clearSelection();
        sort();
    }

    void clearRows() {
        setRows(List.of());
    }

    List<T> allRows() {
        return sorted;
    }

    ObservableList<T> enableMultipleSelection() {
        var model = getSelectionModel();
        model.setSelectionMode(SelectionMode.MULTIPLE);
        model.getSelectedItems().addListener((ListChangeListener<T>) change -> {
            if (changingPage) return;
            selected.removeAll(getItems());
            selected.addAll(model.getSelectedItems());
        });
        var clear = Ui.button("Bỏ chọn", false);
        clear.textProperty().bind(Bindings.size(selected).asString("Bỏ chọn (%d)"));
        clear.disableProperty().bind(Bindings.isEmpty(selected));
        clear.setOnAction(event -> {
            selected.clear();
            model.clearSelection();
        });
        pager.getChildren().add(pager.getChildren().size() - 2, clear);
        return selected;
    }

    void selectAllRows() {
        selected.setAll(sorted);
        show(pager.index());
    }

    private void show(int index) {
        int from = index * pageSize;
        changingPage = true;
        try {
            var model = getSelectionModel();
            if (model != null) model.clearSelection();
            getItems().setAll(sorted.subList(from, Math.min(from + pageSize, sorted.size())));
            if (!selected.isEmpty()) {
                for (int i = 0; i < getItems().size(); i++) {
                    if (selected.contains(getItems().get(i))) model.select(i);
                }
            }
            if (!getItems().isEmpty()) scrollTo(0);
            pager.show(index, sorted.size());
        } finally {
            changingPage = false;
        }
    }
}
