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
    fun `managed profiles are detected from real AOSP hex user flags`() {
        val output = """
            Users:
              UserInfo{0:Owner:13}
              UserInfo{10:Work profile:30}
        """.trimIndent()
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyManagedProfiles(output),
        )
    }

    @Test
    fun `managed profiles are detected with colon names and hex letter flags`() {
        val output = """
            Users:
              UserInfo{0:Owner:13}
              UserInfo{10:Work:corp:profile:3a30}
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
        val ownerWithHighHexFlags = """
            Users:
              UserInfo{0:Owner:4c13}
              UserInfo{11:Guest:1f}
        """.trimIndent()
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyManagedProfiles(ownerWithHighHexFlags),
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
    fun `any malformed user info line prevents false absent`() {
        val malformedWithCleanUser = """
            Users:
              UserInfo{0:Owner:13}
              UserInfo{10:Work profile:nothex}
        """.trimIndent()
        assertEquals(
            BlockerState.UNKNOWN,
            EnvironmentBlockerParser.classifyManagedProfiles(malformedWithCleanUser),
        )
        val malformedWithManagedUser = """
            Users:
              UserInfo{0:Owner:13}
              UserInfo{10:Work profile:30}
              UserInfo{11:Broken:nothex}
        """.trimIndent()
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyManagedProfiles(malformedWithManagedUser),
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
    fun `clean AOSP device policy dump without owner sections is absent`() {
        val cleanDump = """
            Current Device Policy Manager state:
              Immutable state:
                mHasFeature=true
                mIsWatch=false
                mIsAutomotive=false
                mHasTelephonyFeature=false
              DeviceAdminServiceController:
              Encryption Status: encrypted
              Keep profiles running: true
              Other overlayable app resources
        """.trimIndent()
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyOtherOwner(cleanDump, "me.lucky.wasted"),
        )
        val truncated = """
            Current Device Policy Manager state:
              Immutable state:
                mHasFeature=true
        """.trimIndent()
        assertEquals(
            BlockerState.UNKNOWN,
            EnvironmentBlockerParser.classifyOtherOwner(truncated, "me.lucky.wasted"),
        )
    }

    @Test
    fun `real AOSP owner blocks classify own and other owners`() {
        val ownOnlyDump = """
            Current Device Policy Manager state:
              Immutable state:
                mHasFeature=true
              Device Owner:
                admin=ComponentName{me.lucky.wasted/me.lucky.wasted.admin.DeviceAdminReceiver}
                package=me.lucky.wasted
                isOrganizationOwnedDevice=false
                User ID: 0
              Encryption Status: encrypted
              Keep profiles running: true
        """.trimIndent()
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyOtherOwner(ownOnlyDump, "me.lucky.wasted"),
        )
        val otherDeviceOwnerDump = ownOnlyDump.replace(
            "me.lucky.wasted/me.lucky.wasted.admin.DeviceAdminReceiver",
            "com.example.admin/com.example.admin.AdminReceiver",
        )
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyOtherOwner(
                otherDeviceOwnerDump,
                "me.lucky.wasted",
            ),
        )
        val otherProfileOwnerDump = """
            Current Device Policy Manager state:
              Immutable state:
                mHasFeature=true
              Profile Owner (User 10):
                admin=ComponentName{com.example.work/com.example.work.WorkAdmin}
                package=com.example.work
              Encryption Status: encrypted
              Keep profiles running: true
        """.trimIndent()
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyOtherOwner(
                otherProfileOwnerDump,
                "me.lucky.wasted",
            ),
        )
    }

    @Test
    fun `dpm list owners output classifies explicit absence and owners`() {
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyListedOwners("no owners\n", "me.lucky.wasted"),
        )
        val ownOwner = """
            1 owner:
            User  0: admin=me.lucky.wasted/.admin.DeviceAdminReceiver,DeviceOwner
        """.trimIndent()
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyListedOwners(ownOwner, "me.lucky.wasted"),
        )
        val otherOwner = """
            2 owners:
            User  0: admin=me.lucky.wasted/.admin.DeviceAdminReceiver,DeviceOwner
            User 10: admin=com.example.work/.WorkAdmin,ProfileOwner
        """.trimIndent()
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyListedOwners(otherOwner, "me.lucky.wasted"),
        )
        val truncated = """
            2 owners:
            User  0: admin=me.lucky.wasted/.admin.DeviceAdminReceiver,DeviceOwner
        """.trimIndent()
        assertEquals(
            BlockerState.UNKNOWN,
            EnvironmentBlockerParser.classifyListedOwners(truncated, "me.lucky.wasted"),
        )
        assertEquals(
            BlockerState.UNKNOWN,
            EnvironmentBlockerParser.classifyListedOwners("unexpected output", "me.lucky.wasted"),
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
    fun `legacy profile owners collection ignores own component class suffix`() {
        val ownLegacy = """
            mDeviceOwner = null
            mProfileOwners = {0=ComponentInfo{me.lucky.wasted/me.lucky.wasted.admin.DeviceAdminReceiver}}
        """.trimIndent()
        assertEquals(
            BlockerState.ABSENT,
            EnvironmentBlockerParser.classifyOtherOwner(ownLegacy, "me.lucky.wasted"),
        )
        val otherLegacy = """
            mDeviceOwner = null
            mProfileOwners = {10=ComponentInfo{com.example.work/com.example.work.WorkAdmin}}
        """.trimIndent()
        assertEquals(
            BlockerState.PRESENT,
            EnvironmentBlockerParser.classifyOtherOwner(otherLegacy, "me.lucky.wasted"),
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
