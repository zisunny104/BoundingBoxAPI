package dev.boundingbox.api;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ColumnTest {
    /** After one of two boxes was taken away, a new one must not land on the other's hidden block. */
    @Test public void skipsColumnsInUse() {
        assertEquals(5, Main.freeColumn(5, 0, List.of(new int[]{6, 0})));
        assertEquals(7, Main.freeColumn(6, 0, List.of(new int[]{6, 0})));
        assertEquals(8, Main.freeColumn(6, 0, List.of(new int[]{7, 0}, new int[]{6, 0})));
        assertEquals(6, Main.freeColumn(6, 1, List.of(new int[]{6, 0})));
    }
}
