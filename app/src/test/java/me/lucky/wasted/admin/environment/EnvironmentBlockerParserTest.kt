package me.lucky.wasted.admin.environment

import org.junit.Assert.assertEquals
import org.junit.Test

class EnvironmentBlockerParserTest {

    @Test
    fun `accounts present is detected from header or entries`() {
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyAccounts(
                """
                Accounts: 2
                Account {name=alice@example.com, type=com.google}
                """.trimIndent(),
            ),
        )
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyAccounts(
                "Account {name=user@example.com, type=com.example}",
            ),
        )
    }

    @Test
    fun `accounts absent requires explicit zero or no accounts marker`() {
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyAccounts("Accounts: 0"),
        )
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyAccounts("No accounts on this device"),
        )
    }

    @Test
    fun `accounts unknown for blank or uninformative output`() {
        assertEquals(BlockerState.UNKNOWN, EnvironmentBlockerParser.classifyAccounts(""))
        assertEquals(
            BlockerState.UNKNOWN,
            EnvironmentBlockerParser.classifyAccounts("something unexpected"),
        )
    }

    @Test
    fun `managed profiles are detected from user flags`() {
        val output = """
            Users:
              UserInfo{0:Owner:13}
              UserInfo{10:Work profile:48}
        """.trimIndent()
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyManagedProfiles(output),
        )
    }

    @Test
    fun `managed profiles absent when all user flags are unmanaged`() {
        val output = """
            Users:
              UserInfo{0:Owner:13}
              UserInfo{11:Guest:16}
        """.trimIndent()
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyManagedProfiles(output),
        )
    }

    @Test
    fun `managed profiles unknown for blank or unparsable output`() {
        assertEquals(BlockerState.UNKNOWN, EnvironmentBlockerParser.classifyManagedProfiles(""))
        assertEquals(
            BlockerState.UNKNOWN,
            EnvironmentBlockerParser.classifyManagedProfiles("no user lines here"),
        )
        assertEquals(
            BlockerState.UNKNOWN,
            EnvironmentBlockerParser.classifyManagedProfiles("UserInfo{0:Owner:notanumber}"),
        )
    }

    @Test
    fun `other owner absent for explicit null or own-only owner fields`() {
        val nullOwnerOutput = """
            Current Device Policy Manager state:
              Device Owner: null
              Profile Owner (User 0): null
        """.trimIndent()
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyOtherOwner(nullOwnerOutput, "me.lucky.wasted"),
        )
        val ownOutput = """
            Device Owner: ComponentInfo{me.lucky.wasted/me.lucky.wasted.admin.DeviceAdminReceiver}
            Profile Owner (User 0): null
            mProfileOwners = {}
        """.trimIndent()
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyOtherOwner(ownOutput, "me.lucky.wasted"),
        )
        val legacyFields = """
            mDeviceOwner = null
            mProfileOwners = {}
        """.trimIndent()
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyOtherOwner(legacyFields, "me.lucky.wasted"),
        )
    }

    @Test
    fun `other owner present when a non own package is listed`() {
        val deviceOwner = """
            Device Owner: ComponentInfo{com.example.admin/com.example.admin.AdminReceiver}
            Profile Owner (User 0): null
        """.trimIndent()
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyOtherOwner(deviceOwner, "me.lucky.wasted"),
        )
        val profileOwner = """
            Device Owner: null
            Profile Owner (User 10): ComponentInfo{com.example.work/.WorkAdmin}
        """.trimIndent()
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyOtherOwner(profileOwner, "me.lucky.wasted"),
        )
        val legacyField = """
            mDeviceOwner = ComponentInfo{com.example.admin/.Admin}
            mProfileOwners = {}
        """.trimIndent()
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyOtherOwner(legacyField, "me.lucky.wasted"),
        )
        val dhizuku = "Device Owner: ComponentInfo{com.rosan.dhizuku/.server.DhizukuDeviceAdminReceiver}"
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyOtherOwner(dhizuku, "me.lucky.wasted"),
        )
    }

    @Test
    fun `other owner unknown when fields are missing or incomplete`() {
        assertEquals(
            BlockerState.UNKNOWN,
            EnvironmentBlockerParser.classifyOtherOwner("", "me.lucky.wasted"),
        )
        assertEquals(
            BlockerState.UNKNOWN,
            EnvironmentBlockerParser.classifyOtherOwner("unrelated output", "me.lucky.wasted"),
        )
        val onlyDevice = """
            Device Owner: null
        """.trimIndent()
        assertEquals(
            BlockerState.UNKNOWN,
            EnvironmentBlockerParser.classifyOtherOwner(onlyDevice, "me.lucky.wasted"),
        )
    }
}
