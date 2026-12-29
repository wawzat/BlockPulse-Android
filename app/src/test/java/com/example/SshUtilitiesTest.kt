package com.example

import com.example.ssh.CommandSanitizer
import com.example.ssh.PlayerOutputParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SshUtilitiesTest {

    @Test
    fun buildSafeExecCommand_quotesStandardUnixPath() {
        val result = CommandSanitizer.buildSafeExecCommand("/home/minecraft/scripts/", "who_online.sh")
        assertTrue(result.isSuccess)
        assertEquals("'/home/minecraft/scripts/who_online.sh'", result.getOrThrow())
    }

    @Test
    fun buildSafeExecCommand_expandsHomeSafely() {
        val result = CommandSanitizer.buildSafeExecCommand("~/scripts", "who_online.sh")
        assertTrue(result.isSuccess)
        assertEquals("\"\$HOME\"/'scripts/who_online.sh'", result.getOrThrow())
    }

    @Test
    fun buildSafeExecCommand_blocksShellInjectionAndTraversal() {
        assertTrue(
            CommandSanitizer.buildSafeExecCommand("/home/mc; rm -rf /", "who.sh").isFailure,
        )
        assertTrue(
            CommandSanitizer.buildSafeExecCommand("/home/mc", "who.sh && id").isFailure,
        )
        assertTrue(
            CommandSanitizer.buildSafeExecCommand("/home/mc/../etc", "passwd").isFailure,
        )
        assertTrue(
            CommandSanitizer.buildSafeExecCommand("/home/mc", "../evil.sh").isFailure,
        )
    }

    @Test
    fun parsePlayerOutput_handlesVanillaMinecraftList() {
        val parsed = PlayerOutputParser.parse(
            "§aThere are 3 of a max of 20 players online: Steve, Alex, Notch",
        )
        assertEquals(3, parsed.onlineCount)
        assertEquals(20, parsed.maxPlayers)
        assertEquals(listOf("Steve", "Alex", "Notch"), parsed.players)
    }

    @Test
    fun parsePlayerOutput_handlesNewlineAndAnsiCodes() {
        val parsed = PlayerOutputParser.parse(
            "\u001B[32mSteve\u001B[0m\nAlex\nHerobrine\n",
        )
        assertEquals(3, parsed.onlineCount)
        assertEquals(listOf("Steve", "Alex", "Herobrine"), parsed.players)
    }

    @Test
    fun parsePlayerOutput_handlesEmptyServer() {
        val parsed = PlayerOutputParser.parse("There are 0 of a max of 20 players online: ")
        assertEquals(0, parsed.onlineCount)
        assertEquals(20, parsed.maxPlayers)
        assertTrue(parsed.players.isEmpty())
    }

    @Test
    fun parsePlayerOutput_handlesTimestampedPlayersOnlineMultiple() {
        val parsed = PlayerOutputParser.parse(
            "[21:30:17] 2 player(s) online: playerName1, playerName2",
        )
        assertEquals(2, parsed.onlineCount)
        assertEquals(null, parsed.maxPlayers)
        assertEquals(listOf("playerName1", "playerName2"), parsed.players)
        assertEquals("2 players online", parsed.summary)
    }

    @Test
    fun parsePlayerOutput_handlesTimestampedPlayersOnlineZero() {
        val parsed = PlayerOutputParser.parse("[21:30:17] 0 player(s) online:")
        assertEquals(0, parsed.onlineCount)
        assertTrue(parsed.players.isEmpty())
        assertEquals("0 players online", parsed.summary)
    }

    @Test
    fun parsePlayerOutput_handlesTimestampedPlayersOnlineSingleAndExtraLogLines() {
        val parsed = PlayerOutputParser.parse(
            "Querying server...\n[09:05:12] 1 player(s) online: Steve\n[09:05:13] Done",
        )
        assertEquals(1, parsed.onlineCount)
        assertEquals(listOf("Steve"), parsed.players)
        assertEquals("1 player online", parsed.summary)
    }

    @Test
    fun parsePlayerOutput_handlesAnsiEraseLineAndNoPlayersOnlineMessage() {
        val raw = "\r\u001B[K[03:28:04] No players online.\n"
        val cleaned = PlayerOutputParser.stripFormatting(raw).trim()
        assertEquals("[03:28:04] No players online.", cleaned)

        val parsed = PlayerOutputParser.parse(raw)
        assertEquals(0, parsed.onlineCount)
        assertTrue(parsed.players.isEmpty())
        assertEquals("0 players online", parsed.summary)
    }

    @Test
    fun serverProfileSerialization_roundTripsMultipleServers() {
        val servers = listOf(
            com.example.model.ServerProfile(
                id = "srv-1",
                name = "Survival SMP",
                serverIp = "192.168.30.5",
                port = 22,
                username = "admin",
                trustedHostFingerprint = "ssh-ed25519 SHA256:abc",
            ),
            com.example.model.ServerProfile(
                id = "srv-2",
                name = "Creative Realm",
                serverIp = "mc.example.com",
                port = 2222,
                username = "minecraft",
                trustedHostFingerprint = "",
            ),
        )
        val json = com.example.data.SettingsRepository.serializeServers(servers)
        val restored = com.example.data.SettingsRepository.parseServers(json)
        assertEquals(servers, restored)
    }

    @Test
    fun parsePlayerOutput_handlesServerNotRunningMessage() {
        val parsed = PlayerOutputParser.parse("Minecraft server is NOT running.\n")
        assertEquals(false, parsed.isServerRunning)
        assertEquals(0, parsed.onlineCount)
        assertTrue(parsed.players.isEmpty())
        assertEquals("Minecraft server is NOT running.", parsed.summary)
    }

    @Test
    fun parsePlayerOutput_marksRecognizedPlayerStatusAsKnownFormatForSemanticExitCodes() {
        val online = PlayerOutputParser.parse("[10:11:45] 1 player(s) online: wawzat")
        assertTrue(online.isServerRunning)
        assertTrue(online.matchedKnownFormat)
        assertEquals(1, online.onlineCount)
        assertEquals(listOf("wawzat"), online.players)

        val unknownError = PlayerOutputParser.parse("bash: /usr/local/bin/mcwatch.sh: Permission denied")
        assertTrue(unknownError.isServerRunning)
        assertEquals(false, unknownError.matchedKnownFormat)
    }
}
