package com.bluemoon.ui;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TableColumn;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PagedTableTest {
    private static final List<Integer> ROWS = IntStream.rangeClosed(1, 52).boxed().toList();

    @BeforeAll
    static void startToolkit() {
        assumeTrue(!java.awt.GraphicsEnvironment.isHeadless(), "JavaFX needs a display");
        try { Platform.startup(() -> {}); } catch (IllegalStateException running) { /* shared JavaFX toolkit */ }
    }

    @Test
    void sortsAllResultsAndResetsWhenFiltered() throws Exception {
        onFxThread(() -> {
            var table = new PagedTable<Integer>();
            table.setSelectionModel(null);
            var value = Ui.<Integer, Integer>formattedColumn("Value", 60, 80, i -> i, Object::toString);
            table.getColumns().add(value);
            var card = Ui.tableCard(table);
            table.setRows(ROWS);
            assertEquals(ROWS.subList(0, 25), table.getItems());
            var next = button(card, "Trang sau");
            var previous = button(card, "Trang trước");
            assertTrue(previous.isDisabled());
            next.fire();
            assertEquals(26, table.getItems().getFirst());
            next.fire();
            assertEquals(List.of(51, 52), table.getItems());
            assertTrue(next.isDisabled());
            value.setSortType(TableColumn.SortType.DESCENDING);
            table.getSortOrder().add(value);
            assertEquals(52, table.getItems().getFirst());
            next.fire();
            assertEquals(27, table.getItems().getFirst());
            assertEquals(ROWS.reversed(), table.allRows());
            table.setRows(List.of(2, 4));
            assertEquals(List.of(4, 2), table.getItems());
            assertTrue(previous.isDisabled());
            assertTrue(next.isDisabled());
        });
    }

    @Test
    void keepsSelectionsAcrossPagesAndClearsThemOnReload() throws Exception {
        onFxThread(() -> {
            var table = new PagedTable<Integer>();
            var card = Ui.tableCard(table);
            var model = table.getSelectionModel();
            var selection = table.enableMultipleSelection();
            table.setRows(ROWS);
            model.select(1);
            button(card, "Trang sau").fire();
            model.select(2);
            assertEquals(List.of(2, 28), selection);
            button(card, "Trang trước").fire();
            assertTrue(model.isSelected(1));
            model.clearSelection(1);
            assertEquals(List.of(28), selection);
            table.selectAllRows();
            assertEquals(52, selection.size());
            button(card, "Trang sau").fire();
            assertEquals(table.getItems(), model.getSelectedItems());
            card.lookupAll(".button").stream().map(Button.class::cast)
                    .filter(b -> b.getText().startsWith("Bỏ chọn")).findFirst().orElseThrow().fire();
            assertTrue(model.isEmpty());
            assertTrue(selection.isEmpty());
            model.selectFirst();
            table.clearRows();
            assertTrue(selection.isEmpty());
            assertTrue(table.getItems().isEmpty());
        });
    }

    @Test
    void singleSelectionFollowsSortButDoesNotLeakToAnotherPage() throws Exception {
        onFxThread(() -> {
            var table = new PagedTable<Integer>(6);
            var column = Ui.<Integer, Integer>formattedColumn("Value", 60, 80, i -> i, Object::toString);
            table.getColumns().add(column);
            var card = Ui.tableCard(table);
            table.setRows(List.of(3, 1, 2, 4, 5, 6, 7));
            table.getSelectionModel().selectFirst();
            table.getSortOrder().add(column);
            assertEquals(3, table.getSelectionModel().getSelectedItem());
            assertEquals(2, table.getSelectionModel().getSelectedIndex());
            button(card, "Trang sau").fire();
            assertEquals(List.of(7), table.getItems());
            assertNull(table.getSelectionModel().getSelectedItem());
        });
    }

    @Test
    void fullListMatchesResidentFooterAndGrowsWithTheWindow() throws Exception {
        onFxThread(() -> {
            var table = new PagedTable<Integer>();
            var card = Ui.tableCard(table);
            var root = new VBox(card);
            var scene = new Scene(root, 760, 550);
            AppTheme.applyStylesheets(scene);
            table.setRows(IntStream.rangeClosed(1, 2016).boxed().toList());
            root.applyCss();
            root.layout();
            assertEquals("Trang 1/81 · 25 dòng/trang · Tổng 2016 dòng", ((Label) card.lookup(".bm-pager .label")).getText());
            var next = button(card, "Trang sau");
            assertEquals("Trang trước", button(card, "Trang trước").getText());
            assertEquals("Trang sau", next.getText());
            assertTrue(next.localToScene(next.getBoundsInLocal()).getMaxX() <= scene.getWidth());
            assertTrue(next.localToScene(next.getBoundsInLocal()).getMaxY() <= scene.getHeight());
            double height = table.getHeight();
            root.resize(1024, 800);
            root.layout();
            assertEquals(height + 250, table.getHeight(), 1);
            table.clearRows();
            assertTrue(table.pager.isManaged());
            assertTrue(next.isDisabled());
        });
    }

    private static Button button(VBox card, String text) {
        return card.lookupAll(".button").stream().map(Button.class::cast)
                .filter(b -> text.equals(b.getText()) || text.equals(b.getAccessibleText())).findFirst().orElseThrow();
    }

    private static void onFxThread(Runnable check) throws Exception {
        var test = new FutureTask<>(check, null);
        Platform.runLater(test);
        test.get(10, TimeUnit.SECONDS);
    }
}
