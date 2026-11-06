package com.example.paysnap.data.local.room.persistence

import android.util.Log
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.data.local.contract.toStorageSnapshot
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.domain.people.ManagedPerson
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.people.Person
import com.example.paysnap.domain.people.PersonGroup
import java.util.Locale
import java.util.UUID
import org.junit.Assert.assertEquals

/** Owns only a UUID-named test file; each open creates an independent Room instance. */
internal class RoomReliabilityFixture : AutoCloseable {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    val name = "paysnap-b-reliability-${UUID.randomUUID()}.db"
    private val connections = mutableListOf<PaySnapDatabase>()

    fun open(): PaySnapDatabase = Room.databaseBuilder(context, PaySnapDatabase::class.java, name)
        .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
        .build().also { connections.add(it) }

    fun closeConnections() {
        try {
            connections.forEach { it.close() }
        } finally {
            connections.clear()
        }
    }

    override fun close() {
        try { closeConnections() } finally { context.deleteDatabase(name) }
    }
}

internal fun reliabilitySeed() = PeopleManagementState(
    listOf(ManagedPerson(Person("a", "Same")), ManagedPerson(Person("b", "Same")),
        ManagedPerson(Person("c", "Çağrı")), ManagedPerson(Person("d", "Deniz"))),
    listOf(PersonGroup("g", "Group", listOf("b", "a", "c")), PersonGroup("h", "Other", listOf("d", "c"))),
    setOf("retired")
)

/** Independent assertions: do not use the production conflict-comparison implementation as oracle. */
internal fun assertReliabilityState(expected: PeopleManagementState, actual: PeopleManagementState) {
    val a = expected.toStorageSnapshot()
    val b = actual.toStorageSnapshot()
    assertEquals(a.people, b.people)
    assertEquals(a.groups, b.groups)
    assertEquals(a.memberships, b.memberships)
    assertEquals(expected.retiredGroupIds, actual.retiredGroupIds)
}

internal suspend fun <T : Throwable> expectReliabilityFailure(type: Class<T>, block: suspend () -> Unit) {
    try {
        block()
    } catch (failure: Throwable) {
        if (type.isInstance(failure)) return
        throw failure
    }
    throw AssertionError("Expected ${type.simpleName}")
}

/** Emulator observations only; never a pass/fail latency threshold. */
internal class ReliabilityTimings(private val run: String) {
    private val samples = linkedMapOf<String, MutableList<Long>>()

    suspend fun <T> measure(operation: String, block: suspend () -> T): T {
        val start = android.os.SystemClock.elapsedRealtimeNanos()
        val result = block()
        samples.getOrPut(operation) { mutableListOf() }.add(android.os.SystemClock.elapsedRealtimeNanos() - start)
        return result
    }

    fun report() {
        for ((operation, times) in samples) {
            val sorted = times.sorted()
            val message = String.format(Locale.ROOT,
                "PERF run=%s operation=%s n=%d minMs=%.3f medianMs=%.3f avgMs=%.3f maxMs=%.3f",
                run, operation, sorted.size, sorted.first() / 1e6, sorted[sorted.size / 2] / 1e6,
                sorted.average() / 1e6, sorted.last() / 1e6)
            Log.i("PaySnapReliability", message)
        }
    }
}
