package com.example.updatelocker;

import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class VersionFieldsTest {
    public static class Low { public int versionCode; }
    public static class Full { public long longVersionCode; }
    public static class Both extends Low { public long longVersionCode; }
    public static class Incompatible extends Low { public String longVersionCode; }

    @Test public void partialMaskStillNeedsCopy() {
        VersionFields fields = new VersionFields(Both.class);
        Both item = new Both();
        item.versionCode = Integer.MAX_VALUE;
        assertFalse(fields.masked(item));
        assertTrue(fields.write(item, e -> fail(e.toString())));
        assertTrue(fields.masked(item));
        assertEquals(0x7fffffff7fffffffL, item.longVersionCode);
        item.versionCode = 1;
        assertFalse(fields.masked(item));
    }

    @Test public void supportsSingleAndMissingFields() {
        for (Object item : new Object[] { new Low(), new Full() }) {
            VersionFields fields = new VersionFields(item.getClass());
            assertFalse(fields.masked(item));
            assertTrue(fields.write(item, e -> fail(e.toString())));
            assertTrue(fields.masked(item));
        }
        VersionFields none = new VersionFields(Object.class);
        assertFalse(none.available());
        assertFalse(none.write(new Object(), e -> fail(e.toString())));
    }

    @Test public void incompatibleFieldFailsOnlyOnceAndOtherFieldKeepsWorking() {
        VersionFields fields = new VersionFields(Incompatible.class);
        AtomicInteger failures = new AtomicInteger();
        for (int i = 0; i < 100; i++) {
            Incompatible item = new Incompatible();
            assertTrue(fields.write(item, e -> failures.incrementAndGet()));
            assertEquals(Integer.MAX_VALUE, item.versionCode);
            assertTrue(fields.masked(item));
        }
        assertEquals(1, failures.get());
    }
}
