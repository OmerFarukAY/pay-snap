package com.example.paysnap.data.local.room.history

import android.database.Cursor
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.data.local.room.database.*
import com.example.paysnap.data.local.room.entity.BillItemShareEntity
import com.example.paysnap.data.local.room.persistence.*
import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.history.*
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.people.app.PeopleGroupsAppState
import com.example.paysnap.ui.people.app.PeopleGroupsAppViewModel
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** All connections point to one uniquely named, disposable FILE fixture, never paysnap.db. */
class BillHistoryRoomTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext.applicationContext
    private val name = "bill-history-test-${UUID.randomUUID()}.db"
    private val connections = mutableListOf<PaySnapDatabase>()
    private val people = listOf(BillHistoryPerson("b", "Aynı Ad"), BillHistoryPerson("a", "Aynı Ad"))
    private lateinit var productionBefore: Map<String, String>

    @Before fun before() { productionBefore = productionFingerprint() }
    @After fun after() {
        connections.forEach { it.close() }
        check(name.startsWith("bill-history-test-"))
        context.deleteDatabase(name)
        assertEquals("Production paysnap.db/WAL/SHM must remain untouched", productionBefore, productionFingerprint())
    }
    private fun open() = PaySnapDatabaseFactory.create(context, name).also { connections.add(it) }
    private fun equal(id: String = "equal", time: Long = 100) = BillHistoryFactory.equal(id, time, "Eşit hesap", 10001, people)
    private fun item(id: String = "items", time: Long = 100): BillHistoryRecord {
        val state = ItemAssignmentState(people.map { SplitParticipant(it.id) }, listOf(
            SplitLineItem("x", "Ortak yemek", 10001, 3), SplitLineItem("y", "İçecek", 101, 2)),
            allocations = mapOf("x" to ItemAllocation.Shared(listOf("a", "b")),
                "y" to ItemAllocation.Quantities(mapOf("b" to 1, "a" to 1))))
        return BillHistoryFactory.itemBased(id, time, "Ürün hesabı", state, people,
            DiscountPolicy(BillAdjustment.Percentage("d", 1000)), TipPolicy(BillAdjustment.Fixed("t", 500)))
    }

    @Test fun emptyVersionTwoDatabaseHasBothOldAndNewTables() = runBlocking {
        val db = open()
        val sql = db.openHelper.writableDatabase
        assertEquals(2, sql.version)
        val names = sql.query("SELECT name FROM sqlite_master WHERE type='table'").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        assertTrue(names.containsAll(listOf("people", "groups", "group_memberships", "retired_group_ids",
            "bill_records", "bill_participants", "bill_items", "bill_item_shares")))
        assertTrue(PeopleRoomStore(db).load().people.isEmpty())
        assertTrue(BillHistoryStore(db).listRecent().isEmpty())
        Unit
    }

    @Test fun equalAndItemBasedRecordsRoundTripAllAmountsNamesOrderAndPolicies() = runBlocking {
        val store = BillHistoryStore(open())
        for (record in listOf(equal(), item())) {
            store.save(record)
            assertSnapshot(record, requireNotNull(store.getById(record.id)))
        }
        assertNull(store.getById("missing"))
        Unit
    }

    @Test fun closingAndReopeningPreservesCompleteRecords() = runBlocking {
        val first = open()
        val record = item()
        BillHistoryStore(first).save(record)
        first.close()
        assertSnapshot(record, requireNotNull(BillHistoryStore(open()).getById(record.id)))
        Unit
    }

    @Test fun listUsesTimestampThenBinaryIdDescendingWithBoundedPagination() = runBlocking {
        val store = BillHistoryStore(open())
        for ((id, time) in listOf("a" to 1L, "c" to 10L, "b" to 10L, "d" to Long.MAX_VALUE)) store.save(equal(id, time))
        assertEquals(listOf("d", "c", "b", "a"), store.listRecent().map { it.id })
        assertEquals(listOf("c", "b"), store.listRecent(2, 1).map { it.id })
        assertTrue(store.listRecent(2, 10).isEmpty())
        expect<IllegalArgumentException> { store.listRecent(0) }
        expect<IllegalArgumentException> { store.listRecent(101) }
        expect<IllegalArgumentException> { store.listRecent(1, -1) }
        Unit
    }

    @Test fun duplicateIdAbortsRatherThanReplacingOriginalRecord() = runBlocking {
        val db = open(); val store = BillHistoryStore(db)
        val original = item("same")
        store.save(original)
        expect<SQLiteConstraintException> { store.save(equal("same", 200)) }
        assertSnapshot(original, requireNotNull(store.getById("same")))
        assertEquals(1, store.listRecent().size)
        Unit
    }

    @Test fun deletingRecordCascadesOnlyItsOwnRowsAndIsAtomicOnFailure() = runBlocking {
        val db = open(); val store = BillHistoryStore(db)
        val record = item()
        store.save(record); store.save(equal())
        db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_history_delete BEFORE DELETE ON bill_item_shares
            WHEN OLD.participantId = 'a' BEGIN SELECT RAISE(ABORT, 'test delete failure'); END""")
        expect<SQLiteConstraintException> { store.deleteById(record.id) }
        assertSnapshot(record, requireNotNull(store.getById(record.id)))
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_history_delete")
        assertTrue(store.deleteById(record.id)); assertFalse(store.deleteById(record.id))
        assertNull(store.getById(record.id)); assertNotNull(store.getById("equal"))
        for (table in listOf("bill_participants", "bill_items", "bill_item_shares")) {
            db.openHelper.writableDatabase.query("SELECT count(*) FROM $table WHERE billId = 'items'").use {
                assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
            }
        }
        Unit
    }

    @Test fun failureAfterHeaderAndChildrenRollsBackEveryPartialRow() = runBlocking {
        val db = open(); val store = BillHistoryStore(db)
        store.save(equal())
        db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_history_share BEFORE INSERT ON bill_item_shares
            WHEN NEW.participantId = 'a' BEGIN SELECT RAISE(ABORT, 'test insertion failure'); END""")
        expect<SQLiteConstraintException> { store.save(item()) }
        assertNull(store.getById("items"))
        for (table in listOf("bill_participants", "bill_items", "bill_item_shares")) {
            db.openHelper.writableDatabase.query("SELECT count(*) FROM $table WHERE billId = 'items'").use {
                assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
            }
        }
        assertEquals(listOf("equal"), store.listRecent().map { it.id })
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_history_share")
        store.save(item()); assertNotNull(store.getById("items"))
        Unit
    }

    @Test fun realExportedV1MigratesWithoutChangingAnyLegacyRowOrOrdering() = runBlocking {
        val before = createVersionOne()
        val db = open()
        val after = legacySignature { db.openHelper.writableDatabase.query(it) }
        assertEquals(before, after)
        assertEquals(2, db.openHelper.writableDatabase.version)
        val directory = PeopleRoomStore(db).load()
        assertEquals(listOf("b", "c", "a"), directory.people.map { it.person.id })
        assertEquals(listOf("g2", "g1"), directory.groups.map { it.id })
        assertEquals(listOf("a", "c", "b"), directory.findGroup("g1")!!.memberIds)
        assertEquals(setOf("retired"), directory.retiredGroupIds)
        val store = BillHistoryStore(db)
        store.save(equal()); store.save(item())
        assertEquals(2, store.listRecent().size)
        assertEquals(before, legacySignature { db.openHelper.writableDatabase.query(it) })
        Unit
    }

    @Test fun missingMigrationRefusesV1WithoutDestructiveFallback() = runBlocking {
        val before = createVersionOne()
        val unconfigured = Room.databaseBuilder(context, PaySnapDatabase::class.java, name).build()
        try { expect<IllegalStateException> { unconfigured.openHelper.writableDatabase } } finally { unconfigured.close() }
        val raw = SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            assertEquals(1, raw.version)
            assertEquals(before, legacySignature { raw.rawQuery(it, null) })
        } finally { raw.close() }
        assertEquals(2, open().openHelper.writableDatabase.version)
        Unit
    }

    @Test fun publicProductionViewModelFactoryUsesRegisteredMigrationWithFixtureName() = runBlocking {
        val before = createVersionOne()
        val owners = ViewModelStore()
        var model: PeopleGroupsAppViewModel? = null
        try {
            instrumentation.runOnMainSync { model = ViewModelProvider(owners,
                PeopleGroupsAppViewModel.factory(context, name))[PeopleGroupsAppViewModel::class.java] }
            val currentModel = requireNotNull(model)
            val ready = withTimeout(15000) { currentModel.state.first { it is PeopleGroupsAppState.Ready } } as PeopleGroupsAppState.Ready
            assertTrue(withTimeout(15000) { ready.coordinator.initialLoad.await().succeeded })
            assertEquals(listOf("b", "c", "a"), ready.coordinator.state.value.snapshot!!.people.map { it.person.id })
        } finally {
            instrumentation.runOnMainSync { owners.clear() }
            model?.let { currentModel -> withTimeout(15000) { currentModel.awaitClosed() } }
        }
        val db = open()
        assertEquals(2, db.openHelper.writableDatabase.version)
        assertEquals(before, legacySignature { db.openHelper.writableDatabase.query(it) })
        Unit
    }

    @Test fun renameAndPhysicalDeletionCannotRewriteHistoricalNamesOrMoney() = runBlocking {
        createVersionOne()
        val db = open(); val history = BillHistoryStore(db)
        val original = item(); history.save(original)
        val directoryStore = PeopleRoomStore(db)
        val before = directoryStore.load()
        val next = PeopleManagement().renamePerson(before, "a", "Bugünkü yeni ad")
        directoryStore.saveTransition(before, next)
        assertSnapshot(original, requireNotNull(history.getById(original.id)))
        db.openHelper.writableDatabase.execSQL("DELETE FROM group_memberships WHERE personId = 'a'")
        db.openHelper.writableDatabase.execSQL("DELETE FROM people WHERE id = 'a'")
        assertSnapshot(original, requireNotNull(history.getById(original.id)))
        assertEquals("Aynı Ad", history.getById(original.id)!!.participants[1].person.displayName)
        Unit
    }

    @Test fun sqliteEnforcesCompositeReferencesAndCorruptMoneyIsRejectedOnRead() = runBlocking {
        val db = open(); val store = BillHistoryStore(db)
        store.save(item())
        expect<SQLiteConstraintException> { db.billHistoryDao().insertShares(listOf(BillItemShareEntity("items", "x", "unknown", 9, 0, null))) }
        expect<SQLiteConstraintException> { db.billHistoryDao().insertShares(listOf(BillItemShareEntity("missing-bill", "x", "b", 0, 1, null))) }
        db.openHelper.writableDatabase.execSQL("UPDATE bill_participants SET netKurus = netKurus + 1 WHERE billId = 'items' AND participantId = 'a'")
        expect<IllegalArgumentException> { store.getById("items") }
        Unit
    }

    private fun createVersionOne(): List<List<String>> {
        val bytes = instrumentation.context.assets.open("paysnap-schema-v1.json").use { it.readBytes() }
        val schema = JSONObject(String(bytes, Charsets.UTF_8)).getJSONObject("database")
        assertEquals(1, schema.getInt("version"))
        assertEquals("0e5a92070394cfe58db1baf5cbe0afc9", schema.getString("identityHash"))
        context.getDatabasePath(name).parentFile!!.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null)
        try {
            db.execSQL("PRAGMA foreign_keys=ON")
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i); val table = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                // Room omits the property for tables without indices in the preserved v1 export.
                val indices = entity.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                }
            }
            val queries = schema.getJSONArray("setupQueries")
            for (i in 0 until queries.length()) db.execSQL(queries.getString(i))
            db.execSQL("INSERT INTO people VALUES ('a','Eski Ahmet',1,30),('b','Eski Ayşe',1,10),('c','Pasif kişi',0,20)")
            db.execSQL("INSERT INTO groups VALUES ('g1','Eski grup',20),('g2','Boş grup',10)")
            db.execSQL("INSERT INTO group_memberships VALUES ('g1','a',9),('g1','c',11),('g1','b',22)")
            db.execSQL("INSERT INTO retired_group_ids VALUES ('retired')")
            db.version = 1
            return legacySignature { db.rawQuery(it, null) }
        } finally { db.close() }
    }
    private fun legacySignature(query: (String) -> Cursor): List<List<String>> = listOf(
        "SELECT id,displayName,isActive,position FROM people ORDER BY id",
        "SELECT id,name,position FROM groups ORDER BY id",
        "SELECT groupId,personId,memberOrder FROM group_memberships ORDER BY groupId,memberOrder",
        "SELECT id FROM retired_group_ids ORDER BY id"
    ).flatMap { sql -> query(sql).use { cursor -> buildList {
        while (cursor.moveToNext()) add((0 until cursor.columnCount).map { cursor.getString(it) })
    } } }
    private fun assertSnapshot(expected: BillHistoryRecord, actual: BillHistoryRecord) {
        assertEquals(expected.id, actual.id); assertEquals(expected.createdAtEpochMillis, actual.createdAtEpochMillis)
        assertEquals(expected.title, actual.title); assertEquals(expected.type, actual.type); assertEquals(expected.currency, actual.currency)
        assertEquals(expected.totals, actual.totals); assertEquals(expected.participants, actual.participants)
        assertEquals(expected.discountPolicy, actual.discountPolicy); assertEquals(expected.tipPolicy, actual.tipPolicy)
        assertEquals(expected.items.map { listOf(it.id, it.name, it.quantity, it.lineTotalKurus, it.mode, it.shares) },
            actual.items.map { listOf(it.id, it.name, it.quantity, it.lineTotalKurus, it.mode, it.shares) })
    }
    private suspend inline fun <reified T : Throwable> expect(crossinline action: suspend () -> Any?) {
        try { action(); fail("Expected ${T::class.java.simpleName}") } catch (error: Throwable) { if (error !is T) throw error }
    }
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun productionFingerprint(): Map<String, String> = listOf("", "-wal", "-shm").mapNotNull { suffix ->
        val file = context.getDatabasePath(PeopleGroupsAppViewModel.DATABASE_NAME + suffix)
        if (file.exists()) suffix to sha(file.readBytes()) else null
    }.toMap()
}
