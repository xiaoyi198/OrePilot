package com.example.orepilot.client;

import com.example.orepilot.client.DepotState.Transit;

import java.nio.file.*;
import java.util.*;

/**
 * The next handoff is recorded before a click. The large inventory index is committed once per
 * trip.
 */
record DepotJournal(String origin, Map<Integer, Transit> freight) {
    DepotJournal {
        Objects.requireNonNull(origin);
        if (freight.isEmpty() || freight.size() > 36)
            throw new IllegalArgumentException("invalid shipment");
        for (var e : freight.entrySet()) {
            var parcel = e.getValue();
            if (e.getKey() < 0
                    || e.getKey() >= 36
                    || e.getKey() != parcel.slot()
                    || parcel.baseline() < 0
                    || parcel.stack().count() <= 0
                    || (long) parcel.stack().count() + parcel.baseline() > parcel.stack().max()
                    || parcel.to() == null
                    || parcel.from() == null) throw new IllegalArgumentException("invalid parcel");
        }
        freight = Collections.unmodifiableMap(new LinkedHashMap<>(freight));
    }

    static Path path(Path index) {
        return index.resolveSibling(index.getFileName() + ".transit");
    }

    static Optional<DepotJournal> read(Path index) {
        var file = path(index);
        return Optional.ofNullable(WorldFiles.read(file, DepotJournal.class, () -> null));
    }

    boolean save(Path index) {
        return WorldFiles.write(path(index), this);
    }

    static void clear(Path index) throws java.io.IOException {
        Files.deleteIfExists(path(index));
    }
}
