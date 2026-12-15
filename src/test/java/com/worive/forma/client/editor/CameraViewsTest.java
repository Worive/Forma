package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState.CameraView;

public class CameraViewsTest {

    private final AtomicReference<String[]> saved = new AtomicReference<>(new String[0]);
    private final CameraViews views = new CameraViews();

    {
        views.bind(new String[] { "garbage" }, saved::set);
    }

    private static CameraView at(double x, int dimension) {
        return new CameraView(x, 64.5, -3, 90, 30, true, dimension);
    }

    @Test
    public void editsPersistAndReload() {
        views.add("", at(1, 0));
        views.add("Tower | north", at(2, -1));
        views.add("Gate", at(3, 0));
        views.move(2, -1);
        views.rename(0, " Home ");
        views.update(1, at(9, 0));
        views.remove(2);
        CameraViews reloaded = new CameraViews();
        reloaded.bind(saved.get(), lines -> {});
        assertEquals(views.list(), reloaded.list());
        assertEquals(
            "Home",
            reloaded.list()
                .get(0)
                .name());
        assertEquals(
            "Gate",
            reloaded.list()
                .get(1)
                .name());
        assertEquals(
            at(9, 0),
            reloaded.list()
                .get(1)
                .view());
    }

    @Test
    public void namesWithSeparatorsSurvive() {
        views.add("Tower | north", at(2, -1));
        CameraViews reloaded = new CameraViews();
        reloaded.bind(saved.get(), lines -> {});
        assertEquals(
            "Tower | north",
            reloaded.list()
                .get(0)
                .name());
        assertEquals(
            -1,
            reloaded.list()
                .get(0)
                .view()
                .dimension());
    }
}
