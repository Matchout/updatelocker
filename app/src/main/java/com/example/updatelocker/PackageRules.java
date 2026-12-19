package com.example.updatelocker;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/** Shared storage format for the settings UI and read-only store processes. */
final class PackageRules {
    private PackageRules() {}

    static Set<String> parse(String csv) {
        if (csv == null || csv.isEmpty()) return Collections.emptySet();
        Set<String> packages = new HashSet<>();
        for (String item : csv.split(",")) {
            String name = item.trim();
            if (!name.isEmpty()) packages.add(name);
        }
        return Collections.unmodifiableSet(packages);
    }

    static String serialize(Set<String> packages) {
        return String.join(",", new TreeSet<>(packages));
    }
}
