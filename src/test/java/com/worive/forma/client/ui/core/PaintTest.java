package com.worive.forma.client.ui.core;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.Test;

public class PaintTest {

    @Test
    public void wrapBreaksAtSpacesAndEllipsizesTheLastLine() {
        assertEquals(List.of("aaa bb", "cc dd"), Paint.wrap("aaa bb cc dd", 6, 3, String::length));
        assertEquals(List.of("short"), Paint.wrap("short", 10, 3, String::length));
        assertEquals(List.of("aaaa…", "b"), Paint.wrap("aaaaaaaa b", 5, 3, String::length));
        assertEquals(List.of("aa bb", "cc d…"), Paint.wrap("aa bb cc dd ee", 5, 2, String::length));
    }
}
