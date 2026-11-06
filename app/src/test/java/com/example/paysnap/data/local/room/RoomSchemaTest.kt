package com.example.paysnap.data.local.room

import com.example.paysnap.data.local.room.database.PaySnapDatabase
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the real exported schema, not SQLite enforcement or runtime CRUD. */
class RoomSchemaTest {
    @Test fun exportedSchemaBelongsToDatabaseVersionOneWithExactlyFourTables() {
        val schema = schema()
        assertEquals(1, schema.getInt("formatVersion"))
        val database = schema.getJSONObject("database")
        assertEquals(1, database.getInt("version"))
        assertTrue(database.getString("identityHash").isNotBlank())
        assertEquals(setOf("people", "groups", "group_memberships", "retired_group_ids"), tables().keys)
        assertEquals(4, database.getJSONArray("entities").length())
    }

    @Test fun peopleHasExplicitPrimaryKeyBooleanStorageAndUniquePositionOnly() {
        val table = tables().getValue("people")
        assertColumns(table, mapOf("id" to "TEXT", "displayName" to "TEXT", "isActive" to "INTEGER", "position" to "INTEGER"))
        assertPrimaryKey(table, listOf("id"))
        assertEquals(mapOf(listOf("position") to true), indices(table))
        assertEquals(0, table.optJSONArray("foreignKeys")?.length() ?: 0)
    }

    @Test fun groupsHasSeparateIdentityNameAndUniquePositionWithoutEmbeddedMembers() {
        val table = tables().getValue("groups")
        assertColumns(table, mapOf("id" to "TEXT", "name" to "TEXT", "position" to "INTEGER"))
        assertPrimaryKey(table, listOf("id"))
        assertEquals(mapOf(listOf("position") to true), indices(table))
        assertEquals(0, table.optJSONArray("foreignKeys")?.length() ?: 0)
    }

    @Test fun membershipHasCompositeKeyUniqueGroupOrderAndPersonLookupIndex() {
        val table = tables().getValue("group_memberships")
        assertColumns(table, mapOf("groupId" to "TEXT", "personId" to "TEXT", "memberOrder" to "INTEGER"))
        assertPrimaryKey(table, listOf("groupId", "personId"))
        assertEquals(mapOf(listOf("groupId", "memberOrder") to true, listOf("personId") to false), indices(table))
    }

    @Test fun membershipForeignKeysCascadeOnlyFromGroupAndRestrictPersonDeletion() {
        val foreignKeys = tables().getValue("group_memberships").getJSONArray("foreignKeys")
        assertEquals(2, foreignKeys.length())
        val byParent = (0 until foreignKeys.length()).map { foreignKeys.getJSONObject(it) }.associateBy { it.getString("table") }
        assertEquals(setOf("groups", "people"), byParent.keys)
        for ((parent, column, deletion) in listOf(Triple("groups", "groupId", "CASCADE"), Triple("people", "personId", "RESTRICT"))) {
            val key = byParent.getValue(parent)
            assertEquals(listOf(column), strings(key.getJSONArray("columns")))
            assertEquals(listOf("id"), strings(key.getJSONArray("referencedColumns")))
            assertEquals(deletion, key.getString("onDelete"))
            assertEquals("NO ACTION", key.getString("onUpdate"))
        }
    }

    @Test fun retiredIdHasItsOwnPrimaryKeyAndNoReferenceToDeletedGroup() {
        val table = tables().getValue("retired_group_ids")
        assertColumns(table, mapOf("id" to "TEXT"))
        assertPrimaryKey(table, listOf("id"))
        assertTrue(indices(table).isEmpty())
        assertEquals(0, table.optJSONArray("foreignKeys")?.length() ?: 0)
    }

    private fun schema(): JSONObject {
        val workingDirectory = File(requireNotNull(System.getProperty("user.dir")) { "Working directory is unavailable." })
        val moduleDirectory = if (workingDirectory.name == "app") workingDirectory else File(workingDirectory, "app")
        val file = File(moduleDirectory, "schemas/${PaySnapDatabase::class.java.name}/1.json")
        assertTrue("Run :app:kspDebugKotlin first; missing exported schema: $file", file.isFile)
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    private fun tables(): Map<String, JSONObject> {
        val entities = schema().getJSONObject("database").getJSONArray("entities")
        return (0 until entities.length()).map { entities.getJSONObject(it) }.associateBy { it.getString("tableName") }
    }

    private fun assertColumns(table: JSONObject, expected: Map<String, String>) {
        val fields = table.getJSONArray("fields")
        assertEquals(expected.size, fields.length())
        val actual = (0 until fields.length()).map { fields.getJSONObject(it) }
        assertTrue(actual.all { it.getBoolean("notNull") })
        assertEquals(expected, actual.associate { it.getString("columnName") to it.getString("affinity") })
    }

    private fun assertPrimaryKey(table: JSONObject, columns: List<String>) {
        val key = table.getJSONObject("primaryKey")
        assertFalse(key.getBoolean("autoGenerate"))
        assertEquals(columns, strings(key.getJSONArray("columnNames")))
    }

    private fun indices(table: JSONObject): Map<List<String>, Boolean> {
        val indices = table.optJSONArray("indices") ?: return emptyMap()
        val entries = (0 until indices.length()).map { indices.getJSONObject(it) }
        val result = entries.associate { strings(it.getJSONArray("columnNames")) to it.getBoolean("unique") }
        assertEquals("Redundant duplicate indices", entries.size, result.size)
        return result
    }

    private fun strings(array: JSONArray): List<String> = (0 until array.length()).map { array.getString(it) }
}
