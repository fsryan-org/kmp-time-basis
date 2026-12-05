package com.fsryan.util.timebasis.ktor.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.fsryan.util.timebasis.FSTimeBasis;
import com.fsryan.util.timebasis.FSTimeBasisBlockingStorage;
import com.fsryan.util.timebasis.FSTimeBasisBootIdentifierSource;
import com.fsryan.util.timebasis.FSTimeBasisClock;
import com.fsryan.util.timebasis.FSTimeBasisClockFactory;
import com.fsryan.util.timebasis.FSTimeBasisListenerRegistration;
import com.fsryan.util.timebasis.FSTimeBasisNotSyncedException;
import com.fsryan.util.timebasis.FSTimeBasisPersistence;
import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust;
import com.fsryan.util.timebasis.FSTimeBasisResync;
import com.fsryan.util.timebasis.FSTimeBasisSource;
import com.fsryan.util.timebasis.FSTimeBasisSourceType;
import com.fsryan.util.timebasis.FSTimeBasisSyncStatus;
import com.fsryan.util.timebasis.FSTimeBasisUptimeSource;
import com.fsryan.util.timebasis.FSTimeBasisUtil;
import com.fsryan.util.timebasis.ktor.client.FSTimeBasisKtorClientUtil;
import com.fsryan.util.timebasis.ktor.protocol.FSTimeBasisProtocol;
import com.fsryan.util.timebasis.ktor.protocol.FSTimeBasisProtocolFactory;
import io.ktor.client.HttpClient;
import io.ktor.client.HttpClientJvmKt;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import kotlin.Unit;
import kotlin.time.Instant;
import org.junit.Test;

/**
 * Uses the library the way a Java application would. Its value is mostly that it compiles: every call here is one a
 * Java consumer has to be able to write.
 */
public class FSTimeBasisJavaConsumerTest {

    private static final Instant SERVER_TIME = Instant.Companion.parse("2026-11-27T10:15:30.123456789Z");

    /** A store as a Java application would write one. */
    private static final class MemoryStorage implements FSTimeBasisBlockingStorage {
        private volatile String stored;

        @Override
        public String read() {
            return stored;
        }

        @Override
        public void write(String value) {
            stored = value;
        }

        @Override
        public void clear() {
            stored = null;
        }
    }

    private static FSTimeBasis awaitBasis(FSTimeBasisClock clock) throws InterruptedException {
        AtomicReference<FSTimeBasis> heard = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        FSTimeBasisListenerRegistration registration = FSTimeBasisUtil.addBasisListener(clock, basis -> {
            heard.set(basis);
            latch.countDown();
        });
        clock.sync();
        assertTrue("no basis within 10 seconds", latch.await(10, TimeUnit.SECONDS));
        registration.remove();
        return heard.get();
    }

    @Test
    public void shouldSyncWithABlockingFunctionAndTellAListener() throws InterruptedException {
        FSTimeBasisSource source =
            FSTimeBasisUtil.blockingFunctionSource(FSTimeBasisSource.Companion, "java", () -> SERVER_TIME);
        FSTimeBasisClock clock = FSTimeBasisClockFactory.create(List.of(source));

        FSTimeBasis basis = awaitBasis(clock);
        clock.dispose();

        assertEquals("java", basis.getSourceId());
        assertEquals(FSTimeBasisSourceType.Function, basis.getSourceType());
    }

    @Test
    public void shouldConvertAnUptimeReadingTakenBeforeTheSync() throws InterruptedException {
        long eventUptime = FSTimeBasisUtil.systemUptimeNanoseconds(FSTimeBasisUptimeSource.Companion);
        FSTimeBasisClock clock = FSTimeBasisClockFactory.create(
            List.of(FSTimeBasisUtil.blockingFunctionSource(FSTimeBasisSource.Companion, "java", () -> SERVER_TIME))
        );

        FSTimeBasis basis = awaitBasis(clock);
        clock.dispose();

        long eventMillis = FSTimeBasisUtil.timeAtUptimeNanoseconds(clock, eventUptime).toEpochMilliseconds();
        long syncMillis = basis.getSyncedTime().toEpochMilliseconds();
        assertTrue("the event came before the sync", eventMillis <= syncMillis);
        long eventMillisByBasis =
            FSTimeBasisUtil.timeAtUptimeNanoseconds(basis, eventUptime).toEpochMilliseconds();
        assertEquals(eventMillis, eventMillisByBasis);
        assertTrue(FSTimeBasisUtil.uptimeAtSyncNanoseconds(basis) >= eventUptime);
        assertTrue(FSTimeBasisUtil.errorBoundNanoseconds(basis) >= 0);
        assertNotNull(clock.now());
    }

    @Test
    public void shouldThrowBeforeTheFirstSync() {
        FSTimeBasisClock clock = FSTimeBasisClockFactory.create(
            List.of(FSTimeBasisUtil.blockingFunctionSource(FSTimeBasisSource.Companion, "java", () -> SERVER_TIME))
        );

        assertNull(clock.getBasis().getValue());
        assertThrows(FSTimeBasisNotSyncedException.class, clock::now);
        clock.dispose();
    }

    @Test
    public void shouldTellAStatusListenerWhyTheSyncFailed() throws InterruptedException {
        FSTimeBasisSource source = FSTimeBasisUtil.blockingFunctionSource(FSTimeBasisSource.Companion, "java", () -> {
            throw new java.io.IOException("the server is down");
        });
        FSTimeBasisClock clock = FSTimeBasisClockFactory.create(List.of(source));
        AtomicReference<FSTimeBasisSyncStatus.Failed> failed = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        FSTimeBasisListenerRegistration registration = FSTimeBasisUtil.addSyncStatusListener(clock, status -> {
            if (status instanceof FSTimeBasisSyncStatus.Failed) {
                failed.set((FSTimeBasisSyncStatus.Failed) status);
                latch.countDown();
            }
        });

        clock.sync();

        assertTrue("no failure within 10 seconds", latch.await(10, TimeUnit.SECONDS));
        registration.remove();
        clock.dispose();
        assertEquals("java", failed.get().getFailures().get(0).getSourceId());
    }

    @Test
    public void shouldPersistThroughAStoreWrittenInJava() throws InterruptedException {
        MemoryStorage storage = new MemoryStorage();
        FSTimeBasisBootIdentifierSource bootIdentifierSource = () -> "boot-1";
        FSTimeBasisPersistence persistence = FSTimeBasisUtil.create(
            FSTimeBasisPersistence.Companion,
            storage,
            FSTimeBasisPersistenceTrust.WallClockAllowed,
            TimeUnit.DAYS.toMillis(1),
            bootIdentifierSource
        );
        FSTimeBasisClock clock = FSTimeBasisClockFactory.create(
            List.of(FSTimeBasisUtil.blockingFunctionSource(FSTimeBasisSource.Companion, "java", () -> SERVER_TIME)),
            persistence
        );

        awaitBasis(clock);
        clock.dispose();

        // The write follows the emission on the clock's own thread.
        for (int attempt = 0; attempt < 100 && storage.read() == null; attempt++) {
            Thread.sleep(10);
        }
        assertNotNull(storage.read());
        assertNull(FSTimeBasisBootIdentifierSource.Companion.none().bootIdentifier());
    }

    @Test
    public void shouldSyncByItselfWhenGivenAResyncSchedule() throws InterruptedException {
        FSTimeBasisResync resync = FSTimeBasisUtil.create(FSTimeBasisResync.Companion, TimeUnit.MINUTES.toMillis(30));
        FSTimeBasisClock clock = FSTimeBasisClockFactory.create(
            List.of(FSTimeBasisUtil.blockingFunctionSource(FSTimeBasisSource.Companion, "java", () -> SERVER_TIME)),
            null,
            resync
        );
        CountDownLatch latch = new CountDownLatch(1);
        FSTimeBasisListenerRegistration registration = FSTimeBasisUtil.addBasisListener(clock, basis -> latch.countDown());

        // No call to sync(): the schedule syncs at once when the clock has no basis.
        boolean synced = latch.await(10, TimeUnit.SECONDS);
        registration.remove();
        clock.dispose();
        assertTrue("no basis within 10 seconds", synced);
    }

    @Test
    public void shouldBuildAResyncScheduleWithTheKotlinDefaults() {
        assertEquals(
            FSTimeBasisUtil.create(FSTimeBasisResync.Companion, TimeUnit.HOURS.toMillis(1), 30_000L),
            FSTimeBasisUtil.create(FSTimeBasisResync.Companion)
        );
    }

    @Test
    public void shouldBuildEverySourceAndProtocolAJavaApplicationCanUse() {
        FSTimeBasisProtocol protocol = FSTimeBasisProtocolFactory.create("X-My-Time");
        HttpClient client = HttpClientJvmKt.HttpClient(config -> Unit.INSTANCE);
        List<String> servers = List.of("time.cloudflare.com");
        FSTimeBasisSource sntp = FSTimeBasisUtil.sntpSource(FSTimeBasisSource.Companion, servers);
        FSTimeBasisSource tuned =
            FSTimeBasisUtil.sntpSource(FSTimeBasisSource.Companion, servers, "ntp", 123, 4, 1_500L);
        FSTimeBasisPersistence platform = FSTimeBasisUtil.system(
            FSTimeBasisPersistence.Companion,
            FSTimeBasisPersistenceTrust.None,
            FSTimeBasisUtil.FS_TIME_BASIS_NO_MAX_AGE
        );
        FSTimeBasisSource server = FSTimeBasisKtorClientUtil.timeBasisServerSource(
            FSTimeBasisSource.Companion,
            "server", client, "https://example.com/time-basis", protocol, 3, 5_000L
        );
        client.close();

        assertEquals("X-My-Time", protocol.getHeaderName());
        assertEquals(FSTimeBasisPersistenceTrust.None, platform.getTrust());
        assertEquals(
            List.of("sntp", "ntp", "server"),
            List.of(sntp.getId(), tuned.getId(), server.getId())
        );
    }
}
