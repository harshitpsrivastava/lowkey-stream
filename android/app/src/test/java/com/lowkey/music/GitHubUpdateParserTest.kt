package com.lowkey.music

import com.lowkey.music.data.GitHubUpdateChecker
import com.lowkey.music.data.GitHubUpdateInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdateParserTest {

    @Test
    fun parsesGradleVersionCodeAndName() {
        val sample = """
            defaultConfig {
                applicationId = "com.lowkey.music"
                versionCode = 7
                versionName = "1.3.2"
            }
        """.trimIndent()
        val (code, name) = GitHubUpdateChecker.parseBuildGradleVersion(sample)
        assertEquals(7, code)
        assertEquals("1.3.2", name)
    }

    @Test
    fun parsesWebConfigVersion() {
        val sample = """export const APP_VERSION = "v118";"""
        assertEquals("v118", GitHubUpdateChecker.parseWebConfigVersion(sample))
        assertNull(GitHubUpdateChecker.parseWebConfigVersion("const x = 1;"))
    }

    @Test
    fun comparesSemverVersionsCorrectly() {
        assertTrue(GitHubUpdateChecker.compareSemver("v1.2.1", "1.2.0") > 0)
        assertTrue(GitHubUpdateChecker.compareSemver("v1.3.0-debug", "1.2.9") > 0)
        assertEquals(0, GitHubUpdateChecker.compareSemver("v1.2.0", "1.2.0"))
        assertTrue(GitHubUpdateChecker.compareSemver("v1.1.9", "1.2.0") < 0)
    }

    @Test
    fun detectsReleaseAndMainUpdates() {
        val (releaseUpdate, releaseSource) = GitHubUpdateChecker.isRemoteUpdateNewer(
            currentVersionName = "1.2.0",
            currentVersionCode = 4,
            releaseTag = "v1.2.1",
            mainVersionName = "1.2.0",
            mainVersionCode = 4
        )
        assertTrue(releaseUpdate)
        assertEquals("release", releaseSource)

        val (mainUpdate, mainSource) = GitHubUpdateChecker.isRemoteUpdateNewer(
            currentVersionName = "1.2.0",
            currentVersionCode = 4,
            releaseTag = "v1.2.0",
            mainVersionName = "1.2.0",
            mainVersionCode = 5
        )
        assertTrue(mainUpdate)
        assertEquals("main", mainSource)

        val (upToDate, noneSource) = GitHubUpdateChecker.isRemoteUpdateNewer(
            currentVersionName = "1.2.0",
            currentVersionCode = 4,
            releaseTag = "v1.2.0",
            mainVersionName = "1.2.0",
            mainVersionCode = 4
        )
        assertFalse(upToDate)
        assertEquals("none", noneSource)
    }

    @Test
    fun parsesReleasesJsonPickingNonDraftAndApkAsset() {
        val raw = """
            [
              {
                "tag_name": "v9.9.9",
                "name": "Draft Release",
                "draft": true,
                "assets": []
              },
              {
                "tag_name": "v1.3.0",
                "name": "Lowkey v1.3.0",
                "draft": false,
                "prerelease": true,
                "published_at": "2026-12-26T12:00:00Z",
                "html_url": "https://github.com/harshitpsrivastava/lowkey-stream/releases/tag/v1.3.0",
                "body": "Added swipe player gestures and GitHub self-updater.",
                "assets": [
                  {
                    "name": "app-debug.apk",
                    "size": 12345678,
                    "browser_download_url": "https://github.com/harshitpsrivastava/lowkey-stream/releases/download/v1.3.0/app-debug.apk"
                  }
                ]
              }
            ]
        """.trimIndent()
        val parsed = GitHubUpdateChecker.parseReleasesJson(raw)
        assertNotNull(parsed)
        assertEquals("v1.3.0", parsed?.tagName)
        assertEquals("app-debug.apk", parsed?.apkAsset?.name)
        assertEquals(12345678L, parsed?.apkAsset?.sizeBytes)
        assertTrue(parsed?.isPrerelease == true)
    }

    @Test
    fun automaticUpdateReminderDeduplicatesDismissedVersionsAndTriggersOnNewerRelease() {
        val releaseUpdate = GitHubUpdateInfo(
            currentVersionName = "1.4.0",
            currentVersionCode = 10,
            latestReleaseTag = "v1.4.1",
            updateAvailable = true,
            updateSource = "release"
        )
        val releaseKey = GitHubUpdateChecker.updateIdentityKey(releaseUpdate)
        assertEquals("release:v1.4.1", releaseKey)
        assertTrue(GitHubUpdateChecker.shouldPromptAutomaticReminder(releaseUpdate, "", autoRemindersEnabled = true))
        assertFalse(GitHubUpdateChecker.shouldPromptAutomaticReminder(releaseUpdate, releaseKey, autoRemindersEnabled = true))
        assertFalse(GitHubUpdateChecker.shouldPromptAutomaticReminder(releaseUpdate, "", autoRemindersEnabled = false))

        val nextRelease = releaseUpdate.copy(latestReleaseTag = "v1.4.2")
        assertTrue(GitHubUpdateChecker.shouldPromptAutomaticReminder(nextRelease, releaseKey, autoRemindersEnabled = true))

        val mainUpdate = GitHubUpdateInfo(
            currentVersionName = "1.4.0",
            currentVersionCode = 10,
            mainVersionName = "1.4.1",
            mainVersionCode = 11,
            mainCommitSha = "abc1234",
            updateAvailable = true,
            updateSource = "main"
        )
        val mainKey = GitHubUpdateChecker.updateIdentityKey(mainUpdate)
        assertEquals("main:11:1.4.1", mainKey)
        assertFalse(
            GitHubUpdateChecker.shouldPromptAutomaticReminder(
                mainUpdate.copy(mainCommitSha = "def5678"),
                mainKey,
                autoRemindersEnabled = true
            )
        )

        val upToDate = releaseUpdate.copy(updateAvailable = false, updateSource = "none")
        assertEquals("", GitHubUpdateChecker.updateIdentityKey(upToDate))
        assertFalse(GitHubUpdateChecker.shouldPromptAutomaticReminder(upToDate, "", autoRemindersEnabled = true))
    }

    @Test
    fun formatsSecurityPatchNoticeOnlyWhenUpdateAvailable() {
        assertNull(GitHubUpdateChecker.securityPatchNoticeMessage(null))

        val base = GitHubUpdateInfo(
            currentVersionName = "1.4.2",
            currentVersionCode = 12,
            updateAvailable = false
        )
        assertNull(GitHubUpdateChecker.securityPatchNoticeMessage(base))

        assertEquals(
            "Update available (v1.5.0): Please update the app with the security patch.",
            GitHubUpdateChecker.securityPatchNoticeMessage(
                base.copy(updateAvailable = true, latestReleaseTag = "v1.5.0")
            )
        )
        assertEquals(
            "Update available (v1.5.0): Please update the app with the security patch.",
            GitHubUpdateChecker.securityPatchNoticeMessage(
                base.copy(updateAvailable = true, mainVersionName = "1.5.0")
            )
        )
        assertEquals(
            "Update available (v1.5.0): Please update the app with the security patch.",
            GitHubUpdateChecker.securityPatchNoticeMessage(
                base.copy(updateAvailable = true, mainVersionName = "v1.5.0")
            )
        )
        assertEquals(
            "Update available (main abc1234): Please update the app with the security patch.",
            GitHubUpdateChecker.securityPatchNoticeMessage(
                base.copy(updateAvailable = true, mainCommitSha = "abc1234")
            )
        )
        assertEquals(
            "Update available: Please update the app with the security patch.",
            GitHubUpdateChecker.securityPatchNoticeMessage(
                base.copy(updateAvailable = true, latestReleaseTag = "   ", mainVersionName = "", mainCommitSha = null)
            )
        )
        assertEquals(
            "Update available (v1.5.0): Please update the app with the security patch.",
            GitHubUpdateChecker.securityPatchNoticeMessage(
                base.copy(
                    updateAvailable = true,
                    updateSource = "main",
                    latestReleaseTag = "v1.4.1",
                    mainVersionName = "1.5.0",
                    mainVersionCode = 13
                )
            )
        )
        assertEquals(
            "Update available (v1.4.2 build 13): Please update the app with the security patch.",
            GitHubUpdateChecker.securityPatchNoticeMessage(
                base.copy(
                    updateAvailable = true,
                    updateSource = "main",
                    latestReleaseTag = "v1.4.1",
                    mainVersionName = "1.4.2",
                    mainVersionCode = 13
                )
            )
        )
        assertEquals(
            "Update available (build 13): Please update the app with the security patch.",
            GitHubUpdateChecker.securityPatchNoticeMessage(
                base.copy(
                    updateAvailable = true,
                    updateSource = "main",
                    latestReleaseTag = "v1.4.1",
                    mainVersionName = null,
                    mainVersionCode = 13,
                    mainCommitSha = "abc1234"
                )
            )
        )
        assertEquals(
            "Update available (main abc1234): Please update the app with the security patch.",
            GitHubUpdateChecker.securityPatchNoticeMessage(
                base.copy(
                    updateAvailable = true,
                    updateSource = "main",
                    latestReleaseTag = "v1.4.1",
                    mainVersionName = null,
                    mainVersionCode = null,
                    mainCommitSha = "abc1234"
                )
            )
        )
        assertEquals(
            "Update available (v1.5.0): Please update the app with the security patch.",
            GitHubUpdateChecker.securityPatchNoticeMessage(
                base.copy(
                    updateAvailable = true,
                    updateSource = "release",
                    latestReleaseTag = "v1.5.0",
                    mainVersionName = "1.4.2",
                    mainVersionCode = 12
                )
            )
        )
    }
}
