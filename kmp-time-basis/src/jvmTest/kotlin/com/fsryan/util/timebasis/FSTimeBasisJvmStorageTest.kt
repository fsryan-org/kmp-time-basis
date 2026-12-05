package com.fsryan.util.timebasis

import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class FSTimeBasisJvmStorageTest {

    @Test
    fun shouldCreateTheStoreWhenTheKeyIsAsLongAsPreferencesAllows() {
        assertNotNull(FSTimeBasisStorage.system("k".repeat(Preferences.MAX_KEY_LENGTH)))
    }

    @Test
    fun shouldRejectAKeyLongerThanPreferencesAllowsWhenTheStoreIsCreated() {
        assertFailsWith<IllegalArgumentException> {
            FSTimeBasisStorage.system("k".repeat(Preferences.MAX_KEY_LENGTH + 1))
        }
    }
}
