package com.demo.integrationmap.server.collect;

import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.model.DescriptorJson;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * A folder of descriptors, one {@code <service>.json} per service: what {@code export} writes, what the live
 * server keeps in {@code <data-dir>/descriptors}, or files saved by hand with curl. Offline mode reads it.
 */
public final class SnapshotFolder {

    /** One readable descriptor file. */
    public record Entry(Path file, String json, Descriptor descriptor, Instant modified) {
        /** The name the service reports, else the file name. */
        public String reportedName() {
            if (descriptor.service() != null && descriptor.service().name() != null && !descriptor.service().name().isBlank()) {
                return descriptor.service().name();
            }
            String name = file.getFileName().toString();
            return name.substring(0, name.length() - ".json".length());
        }
    }

    /** Files that are not descriptors, with the reason. */
    public record Skipped(Path file, String reason) {
    }

    public record Contents(List<Entry> entries, List<Skipped> skipped) {
    }

    private SnapshotFolder() {
    }

    /** File name for a service: unsafe characters become {@code _}. */
    public static String fileName(String service) {
        return service.replaceAll("[^A-Za-z0-9._-]", "_") + ".json";
    }

    /** Every {@code *.json} in the folder (not recursive), in file name order. */
    public static Contents read(Path dir) throws IOException {
        List<Entry> entries = new ArrayList<>();
        List<Skipped> skipped = new ArrayList<>();
        List<Path> files;
        try (Stream<Path> list = Files.list(dir)) {
            files = list.filter(p -> p.getFileName().toString().endsWith(".json") && Files.isRegularFile(p)).sorted().toList();
        }
        for (Path file : files) {
            try {
                String json = Files.readString(file);
                Descriptor descriptor = DescriptorJson.read(json);
                if (!DescriptorFetcher.isDescriptor(descriptor)) {
                    skipped.add(new Skipped(file, "это не дескриптор"));
                    continue;
                }
                entries.add(new Entry(file, json, descriptor, Files.getLastModifiedTime(file).toInstant()));
            } catch (Exception e) {
                skipped.add(new Skipped(file, "не читается как дескриптор: " + e.getClass().getSimpleName()));
            }
        }
        return new Contents(entries, skipped);
    }
}
