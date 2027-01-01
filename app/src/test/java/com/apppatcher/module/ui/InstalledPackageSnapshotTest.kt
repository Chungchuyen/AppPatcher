package com.apppatcher.module.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class InstalledPackageSnapshotTest {
    @Test
    fun filtersMissingBlankAndDuplicatePackages() {
        val checked = mutableListOf<String>()

        val result = installedPackageSnapshot(
            listOf("com.example.one", "com.example.missing", "com.example.one", ""),
        ) { packageName ->
            checked += packageName
            packageName == "com.example.one"
        }

        assertEquals(setOf("com.example.one"), result)
        assertEquals(listOf("com.example.one", "com.example.missing"), checked)
    }
}
