package com.example.orepilot.client;

import java.nio.file.Path;
import java.util.*;

/** FIFO. Repeats go to the end. Disk state never contains permission to start automatically. */
record JobQueue(List<QueuedJob> entries) {
    static final int LIMIT = 48;

    JobQueue {
        entries = List.copyOf(entries);
        if (entries.size() > LIMIT
                || entries.stream().map(QueuedJob::id).distinct().count() != entries.size())
            throw new IllegalArgumentException("Invalid queue");
    }

    JobQueue() {
        this(List.of());
    }

    int size() {
        return entries.size();
    }

    QueuedJob at(int index) {
        return entries.get(index);
    }

    JobQueue append(QueuedJob entry) {
        var list = new ArrayList<>(entries);
        list.add(entry);
        return new JobQueue(list);
    }

    JobQueue remove(int index) {
        var list = new ArrayList<>(entries);
        list.remove(index);
        return new JobQueue(list);
    }

    JobQueue move(int index, int to) {
        var list = new ArrayList<>(entries);
        list.add(to, list.remove(index));
        return new JobQueue(list);
    }

    JobQueue replace(int index, QueuedJob job) {
        var list = new ArrayList<>(entries);
        if (!list.get(index).id().equals(job.id()))
            throw new IllegalStateException("Queue changed");
        list.set(index, job);
        return new JobQueue(list);
    }

    JobQueue finish(QueuedJob expected, long now) {
        if (entries.isEmpty() || !at(0).equals(expected))
            throw new IllegalStateException("Queue changed");
        var result = remove(0);
        return expected.repeats() > 1 ? result.append(expected.again(now)) : result;
    }

    static JobQueue read(Path file) {
        return WorldFiles.read(file, JobQueue.class, JobQueue::new);
    }

    void save(Path file) {
        if (!WorldFiles.write(file, this))
            throw TaskFailure.pause("profile_io", file.getFileName().toString());
    }
}
