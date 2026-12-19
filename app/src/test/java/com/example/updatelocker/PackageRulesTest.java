package com.example.updatelocker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Set;
import org.junit.Test;

public class PackageRulesTest {
    @Test public void missingOrClearedRulesAreEmpty() {
        assertTrue(PackageRules.parse(null).isEmpty());
        assertTrue(PackageRules.parse("").isEmpty());
        assertTrue(PackageRules.parse(" , , ").isEmpty());
        assertEquals("", PackageRules.serialize(Set.of()));
    }

    @Test public void legacyCsvIgnoresWhitespaceAndDuplicates() {
        assertEquals(Set.of("a.app", "b.app"), PackageRules.parse(" b.app,,a.app,b.app, "));
    }

    @Test public void serializationIsStableAndReversible() {
        Set<String> apps = Set.of("z.app", "a.app");
        assertEquals("a.app,z.app", PackageRules.serialize(apps));
        assertEquals(apps, PackageRules.parse(PackageRules.serialize(apps)));
    }

    @Test(expected = UnsupportedOperationException.class)
    public void sharedSnapshotCannotBeModified() {
        PackageRules.parse("a.app").add("b.app");
    }
}
