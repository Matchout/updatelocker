package com.example.updatelocker;

import java.lang.reflect.Field;
import java.util.function.Consumer;

/** Cache framework fields once per process. Never retain query results. */
final class VersionFields {
    static final long LOCKED = ((long) Integer.MAX_VALUE << 32) | Integer.MAX_VALUE;
    private static final int LOW = 1, LONG = 2;
    private final Field low, full;
    private volatile int active;

    VersionFields(Class<?> type) {
        low = find(type, "versionCode");
        full = find(type, "longVersionCode");
        active = (low == null ? 0 : LOW) | (full == null ? 0 : LONG);
    }

    private static Field find(Class<?> type, String name) {
        try {
            return type.getField(name);
        } catch (NoSuchFieldException | SecurityException ignored) {
            return null;
        }
    }

    boolean available() {
        return active != 0;
    }

    boolean masked(Object item) {
        int fields = active;
        try {
            return fields != 0
                    && ((fields & LOW) == 0 || low.getInt(item) == Integer.MAX_VALUE)
                    && ((fields & LONG) == 0 || full.getLong(item) == LOCKED);
        } catch (IllegalAccessException | RuntimeException ignored) {
            // A read failure is not evidence that the write will fail.
            return false;
        }
    }

    // Only the exceptional path takes a lock. Concurrent failures must not restore bits.
    private synchronized void disable(int bit) {
        active &= ~bit;
    }

    boolean write(Object copy, Consumer<Exception> warn) {
        int fields = active;
        boolean changed = false;
        if ((fields & LOW) != 0) {
            try {
                low.setInt(copy, Integer.MAX_VALUE);
                changed = true;
            } catch (IllegalAccessException | IllegalArgumentException e) {
                disable(LOW);
                warn.accept(e);
            } catch (RuntimeException e) {
                warn.accept(e);
            }
        }
        if ((fields & LONG) != 0) {
            try {
                full.setLong(copy, LOCKED);
                changed = true;
            } catch (IllegalAccessException | IllegalArgumentException e) {
                disable(LONG);
                warn.accept(e);
            } catch (RuntimeException e) {
                warn.accept(e);
            }
        }
        return changed;
    }
}
