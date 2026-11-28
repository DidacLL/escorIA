package escoria.proofs.cp2;

import javafx.application.Platform;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

public final class UpdateCoalescer<T> implements AutoCloseable {

    private final ConcurrentLinkedQueue<T> queue = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean batchScheduled = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final long windowMs;
    private final Consumer<List<T>> fxConsumer;
    private final ScheduledExecutorService scheduler;

    private final AtomicInteger submittedCount = new AtomicInteger();
    private final AtomicInteger fxRunnableCount = new AtomicInteger();
    private final AtomicInteger drainedItemCount = new AtomicInteger();
    private final AtomicLong totalFxApplyNanos = new AtomicLong();

    public UpdateCoalescer(long windowMs, Consumer<List<T>> fxConsumer) {
        this.windowMs = windowMs;
        this.fxConsumer = fxConsumer;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "cp2-coalescer");
            t.setDaemon(true);
            return t;
        });
    }

    public void submit(T item) {
        if (closed.get()) {
            return;
        }
        queue.add(item);
        submittedCount.incrementAndGet();
        if (batchScheduled.compareAndSet(false, true)) {
            scheduler.schedule(() -> Platform.runLater(this::drainOnFxThread), windowMs, TimeUnit.MILLISECONDS);
        }
    }

    public void flushNowOnFxThread(Runnable afterFlush) {
        scheduler.execute(() -> Platform.runLater(() -> {
            drainOnFxThread();
            if (afterFlush != null) {
                afterFlush.run();
            }
        }));
    }

    private void drainOnFxThread() {
        batchScheduled.set(false);
        List<T> batch = new ArrayList<>();
        T item;
        while ((item = queue.poll()) != null) {
            batch.add(item);
        }
        if (!batch.isEmpty()) {
            long t0 = System.nanoTime();
            fxRunnableCount.incrementAndGet();
            drainedItemCount.addAndGet(batch.size());
            fxConsumer.accept(batch);
            totalFxApplyNanos.addAndGet(System.nanoTime() - t0);
        }
        if (!queue.isEmpty() && !closed.get() && batchScheduled.compareAndSet(false, true)) {
            scheduler.schedule(() -> Platform.runLater(this::drainOnFxThread), windowMs, TimeUnit.MILLISECONDS);
        }
    }

    public int getSubmittedCount() { return submittedCount.get(); }
    public int getFxRunnableCount() { return fxRunnableCount.get(); }
    public int getDrainedItemCount() { return drainedItemCount.get(); }
    public long getTotalFxApplyNanos() { return totalFxApplyNanos.get(); }

    @Override
    public void close() {
        closed.set(true);
        scheduler.shutdownNow();
    }
}
