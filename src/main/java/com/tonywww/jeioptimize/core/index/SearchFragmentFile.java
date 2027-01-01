package com.tonywww.jeioptimize.core.index;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.zip.CRC32C;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.READ;
import static java.nio.file.StandardOpenOption.WRITE;

/**
 * One bounded slot per installation, holding only the permutation of the last search. No serialized
 * objects, text, server addresses, IDs, stacks or user paths. The context tag rejects unrelated
 * candidates cheaply. A checksum and even an exact tag match never replace the live sort proof.
 */
public final class SearchFragmentFile {
    private static final int FORMAT = 0x4a455401;
    private static final int HEADER = 3 * Integer.BYTES;
    private static final int OVERHEAD = HEADER + Integer.BYTES;
    private static final String NAME = "search-order.bin";

    private SearchFragmentFile() {}

    public record Candidate(int context, int[] positions) {}

    public record Inspection(String status, Candidate candidate) {}

    public static Candidate read(Path directory) throws IOException {
        return inspect(directory).candidate;
    }

    public static Inspection inspect(Path directory) throws IOException {
        if (Files.notExists(directory, NOFOLLOW_LINKS)) return new Inspection("missing", null);
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) return new Inspection("unavailable", null);
        Path file = directory.resolve(NAME);
        if (Files.notExists(file, NOFOLLOW_LINKS)) return new Inspection("missing", null);
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) return new Inspection("unavailable", null);
        Candidate value = readFile(file);
        return value == null ? new Inspection("corrupt", null) : new Inspection("ready", value);
    }

    private static Candidate readFile(Path file) throws IOException {
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) {
            return null;
        }
        try (FileChannel channel = FileChannel.open(file, READ, NOFOLLOW_LINKS)) {
            long length = channel.size();
            if (length < OVERHEAD || length > OVERHEAD + Integer.BYTES * SearchFragments.MAX_ROWS) {
                return null;
            }
            ByteBuffer data = ByteBuffer.allocate((int) length);
            while (data.hasRemaining()) {
                if (channel.read(data) <= 0) {
                    return null;
                }
            }
            data.flip();
            if (data.getInt() != FORMAT) {
                return null;
            }
            int context = data.getInt();
            int size = data.getInt();
            if (!SearchFragments.eligible(size) || length != OVERHEAD + Integer.BYTES * size
                || data.getInt(data.limit() - Integer.BYTES) != checksum(data)) {
                return null;
            }
            int[] positions = new int[size];
            data.asIntBuffer().get(positions);
            return new Candidate(context, positions);
        }
    }

    private static int checksum(ByteBuffer data) {
        CRC32C crc = new CRC32C();
        crc.update(data.array(), 0, data.capacity() - Integer.BYTES);
        return (int) crc.getValue();
    }

    /** Worker only. Do not wait for another process or fall back to a non-atomic replacement. */
    public static boolean write(Path directory, int context, int[] positions, BooleanSupplier current) throws IOException {
        if (!SearchFragments.eligible(positions.length) || !current.getAsBoolean()
            || !SearchFragments.permutation(positions)) {
            return false;
        }
        Files.createDirectories(directory);
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) {
            return false;
        }
        Path temporary = directory.resolve("search-order.pending");
        try (FileChannel owner = FileChannel.open(directory.resolve("search-order.lock"), WRITE, CREATE, NOFOLLOW_LINKS);
             var lock = owner.tryLock()) {
            if (lock == null || !current.getAsBoolean()) {
                return false;
            }
            ByteBuffer data = ByteBuffer.allocate(OVERHEAD + Integer.BYTES * positions.length);
            data.putInt(FORMAT).putInt(context).putInt(positions.length);
            for (int position : positions) {
                data.putInt(position);
            }
            data.putInt(checksum(data)).flip();
            // Only this lock holder may clean up an interrupted write. The live file stays intact.
            Files.deleteIfExists(temporary);
            try {
                try (FileChannel channel = FileChannel.open(temporary, WRITE, CREATE_NEW, NOFOLLOW_LINKS)) {
                    while (data.hasRemaining()) {
                        if (channel.write(data) <= 0) {
                            return false;
                        }
                    }
                }
                Candidate check = readFile(temporary);
                if (check == null || check.context != context || !Arrays.equals(positions, check.positions)
                    || !current.getAsBoolean()) {
                    return false;
                }
                Files.move(temporary, directory.resolve(NAME), ATOMIC_MOVE, REPLACE_EXISTING);
                return true;
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (OverlappingFileLockException busy) {
            return false;
        }
    }
}
