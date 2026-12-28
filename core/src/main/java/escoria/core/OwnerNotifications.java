package escoria.core;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import escoria.protocol.Notification;

/** Owns pending notifications and replies for one Core session. */
final class OwnerNotifications {

    private record Pending(Notification notification, CompletableFuture<String> reply) {}

    private final Map<UUID, Pending> pending = new HashMap<>();
    private boolean accepting;

    synchronized void open() {
        accepting = true;
    }

    /** Closes admission and releases waiters before Core waits for its Runs. */
    synchronized void close() {
        accepting = false;
        for (var entry : pending.values()) {
            if (entry.reply() != null) entry.reply().cancel(true);
        }
        pending.clear();
    }

    UUID post(UUID runId, String message) {
        return register(runId, message, null);
    }

    synchronized boolean update(UUID id, String message) {
        if (id == null) {
            return false;
        }
        var entry = pending.get(id);
        if (entry == null) {
            return false;
        }
        var previous = entry.notification();
        pending.put(
            id,
            new Pending(
                new Notification(
                    previous.id(),
                    previous.runId(),
                    message,
                    previous.expectsReply(),
                    previous.createdAt()
                ),
                entry.reply()
            )
        );
        return true;
    }

    synchronized boolean dismiss(UUID id) {
        if (id == null) {
            return false;
        }
        var entry = pending.remove(id);
        if (entry == null) {
            return false;
        }
        if (entry.reply() != null) {
            entry.reply().cancel(true);
        }
        return true;
    }

    String ask(UUID runId, String message) {
        var reply = new CompletableFuture<String>();
        UUID id = register(runId, message, reply);
        try {
            return reply.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(interrupted);
        } catch (ExecutionException failure) {
            throw new RuntimeException(failure.getCause());
        } finally {
            synchronized (this) {
                pending.remove(id);
            }
        }
    }

    synchronized List<Notification> list() {
        return pending.values().stream()
            .map(Pending::notification)
            .sorted(Comparator.comparing(Notification::createdAt))
            .toList();
    }

    synchronized void respond(UUID id, String answer) {
        var entry = pending.remove(id);
        if (entry != null && entry.reply() != null) entry.reply().complete(answer);
    }

    private synchronized UUID register(UUID runId, String message, CompletableFuture<String> reply) {
        if (!accepting) {
            if (reply != null) throw new CancellationException("Core is not accepting owner questions.");
            return null;
        }
        var id = UUID.randomUUID();
        pending.put(id, new Pending(new Notification(id, runId, message, reply != null, Instant.now()), reply));
        return id;
    }
}
