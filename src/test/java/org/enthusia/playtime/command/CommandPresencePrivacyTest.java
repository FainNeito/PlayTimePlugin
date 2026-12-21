package org.enthusia.playtime.command;

import org.bukkit.command.Command;
import org.bukkit.metadata.FixedMetadataValue;
import org.enthusia.playtime.PlayTimePlugin;
import org.enthusia.playtime.data.model.PlayerProfile;
import org.enthusia.playtime.util.PublicPresence;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class CommandPresencePrivacyTest {
    @Test void suggestionsRespectCommandPermissionsViewerHidingAndVanishMetadata() {
        ServerMock server = MockBukkit.mock();
        try {
            PlayTimePlugin plugin = MockBukkit.load(PlayTimePlugin.class);
            PlayerMock viewer = server.addPlayer("Viewer");
            PlayerMock visible = server.addPlayer("Visible");
            PlayerMock hidden = server.addPlayer("Hidden");
            PlayerMock vanished = server.addPlayer("Vanished");
            viewer.hidePlayer(plugin, hidden);
            vanished.setMetadata("vanished", new FixedMetadataValue(plugin, true));
            var permissions = viewer.addAttachment(plugin);
            permissions.setPermission("playtime.seen", false);
            permissions.setPermission("playtime.firstjoined", false);
            permissions.setPermission("playtime.base", false);
            permissions.setPermission("playtime.admin.base", false);
            permissions.setPermission("playtime.others", true);
            Command command = mock(Command.class);
            String[] all = {""};
            var seen = new SeenCommand(plugin);
            var first = new FirstJoinCommand(plugin);
            var playtime = new PlaytimeCommand(plugin);
            assertEquals(List.of(), seen.onTabComplete(viewer, command, "seen", all));
            assertEquals(List.of(), first.onTabComplete(viewer, command, "firstjoin", all));
            assertEquals(List.of(), playtime.onTabComplete(viewer, command, "playtime", all));
            permissions.setPermission("playtime.seen", true);
            permissions.setPermission("playtime.firstjoined", true);
            permissions.setPermission("playtime.base", true);
            assertEquals(List.of("Viewer", visible.getName()), seen.onTabComplete(viewer, command, "seen", all));
            assertEquals(List.of("Viewer", visible.getName()), first.onTabComplete(viewer, command, "firstjoin", all));
            var targets = playtime.onTabComplete(viewer, command, "playtime", all);
            assertTrue(targets.contains(visible.getName()));
            assertFalse(targets.contains(hidden.getName()));
            assertFalse(targets.contains(vanished.getName()));
            permissions.setPermission("playtime.others", false);
            targets = playtime.onTabComplete(viewer, command, "playtime", all);
            assertTrue(targets.contains("Viewer"));
            assertFalse(targets.contains(visible.getName()));
        } finally { MockBukkit.unmock(); }
    }

    @Test void aStaffPlayerIsPublicOnlyAfterAKnownFalsePresenceCheck() {
        ServerMock server = MockBukkit.mock();
        try {
            var staff = MockBukkit.createMockPlugin("EnthusiaStaff");
            PlayerMock viewer = server.addPlayer("Viewer");
            PlayerMock target = server.addPlayer("Subject");
            String key = "enthusiastaff:hidden_presence";
            assertFalse(PublicPresence.visibleTo(viewer, target));
            assertFalse(PublicPresence.recordable(target));
            target.setMetadata(key, new FixedMetadataValue(staff, "false"));
            assertFalse(PublicPresence.visibleTo(viewer, target)); // untyped marker is not readiness
            target.setMetadata(key, new FixedMetadataValue(staff, true));
            assertFalse(PublicPresence.recordable(target));
            target.setMetadata(key, new FixedMetadataValue(staff, false));
            assertTrue(PublicPresence.recordable(target));
            assertTrue(PublicPresence.visibleTo(viewer, target));
        } finally { MockBukkit.unmock(); }
    }

    @Test void hiddenAndOfflineReadSamePublicBaselineWithoutPrivateNameOrRecentSession() throws Exception {
        ServerMock server = MockBukkit.mock();
        try {
            PlayTimePlugin plugin = MockBukkit.load(PlayTimePlugin.class);
            PlayerMock viewer = server.addPlayer("Viewer");
            // Freeze automatic writes; the test supplies one verified public sample and one private sample.
            plugin.runtime().writeQueue().prepareHandoff(5);
            PlayerMock target = server.addPlayer("CurrentSecret");
            viewer.addAttachment(plugin, "playtime.seen", true);
            target.setMetadata("vanished", new FixedMetadataValue(plugin, true));
            var publicTime = Instant.now().minusSeconds(10 * 86400);
            plugin.runtime().repository().batchUpsertPlayerProfiles(List.of(
                    new PlayerProfile(target.getUniqueId(), "PublicName", null, publicTime, true)));
            plugin.runtime().repository().batchUpsertPlayerProfiles(List.of(
                    new PlayerProfile(target.getUniqueId(), "CurrentSecret", null, Instant.now())));
            assertEquals(List.of(), plugin.runtime().repository().findPublicNameObservations("CurrentSecret"));
            String hidden = firstSeenLine(server, viewer, target.getUniqueId().toString());
            assertTrue(hidden.contains("PublicName") && hidden.contains("Last seen"), hidden);
            assertFalse(hidden.contains("currently online") || hidden.contains("CurrentSecret"), hidden);
            assertTrue(firstSeenLine(server, viewer, "CurrentSecret").contains("No public last-seen record"));
            target.disconnect();
            String offline = firstSeenLine(server, viewer, target.getUniqueId().toString());
            // The relative duration only changes as a function of the clock, not presence.
            assertEquals(hidden.replaceFirst("Last seen .* ago", "Last seen"), offline.replaceFirst("Last seen .* ago", "Last seen"));
            assertTrue(firstSeenLine(server, viewer, "CurrentSecret").contains("No public last-seen record"));
        } finally { MockBukkit.unmock(); }
    }

    @Test void ordinaryMemberCanFindLegacySmpJoinButNotPrivateUpdates() throws Exception {
        ServerMock server = MockBukkit.mock();
        try {
            PlayTimePlugin plugin = MockBukkit.load(PlayTimePlugin.class);
            PlayerMock viewer = server.addPlayer("Member");
            viewer.addAttachment(plugin, "enthusiastaff.inspect", false);
            var repo = plugin.runtime().repository();
            var id = java.util.UUID.randomUUID();
            var old = Instant.parse("2026-11-22T21:19:00Z");
            repo.batchRecordJoins(List.of(new org.enthusia.playtime.data.PlaytimeRepository.JoinRecord(id, old)));
            repo.batchUpsertPlayerProfiles(List.of(new PlayerProfile(id, "SonOfBlood", null, old)));
            repo.batchUpsertPlayerProfiles(List.of(new PlayerProfile(java.util.UUID.randomUUID(), "Public", null,
                    Instant.parse("2026-12-11T09:00:00Z"), true)));
            repo.initSchema();
            assertTrue(viewer.hasPermission("playtime.seen"));
            for (String key : List.of("sonofblood", id.toString())) {
                String line = firstSeenLine(server, viewer, key);
                assertTrue(line.contains("SonOfBlood") && line.contains("Last seen") && !line.contains("Staff history"), line);
            }
            var hidden = Instant.parse("2026-12-20T21:19:00Z");
            repo.batchUpsertPlayerProfiles(List.of(new PlayerProfile(id, "PrivateAlias", null, hidden)));
            repo.recordLastSeen(id, hidden);
            var concealed = java.util.UUID.randomUUID();
            repo.batchRecordJoins(List.of(new org.enthusia.playtime.data.PlaytimeRepository.JoinRecord(concealed, hidden)));
            repo.batchUpsertPlayerProfiles(List.of(new PlayerProfile(concealed, "HiddenOnly", null, hidden)));
            repo.initSchema();
            for (String key : List.of("HiddenOnly", concealed.toString())) {
                String result = firstSeenLine(server, viewer, key);
                assertTrue(result.contains("has joined") && !result.contains("Dec 20") && !result.contains("online"), result);
            }
            var onlyJoin = java.util.UUID.randomUUID();
            repo.batchRecordJoins(List.of(new org.enthusia.playtime.data.PlaytimeRepository.JoinRecord(onlyJoin, old)));
            assertTrue(firstSeenLine(server, viewer, onlyJoin.toString()).contains("has joined"));
            assertTrue(firstSeenLine(server, viewer, "PrivateAlias").contains("No public last-seen record"));
            assertTrue(firstSeenLine(server, viewer, "SonOfBlood").contains("Nov 22"));
            assertTrue(firstSeenLine(server, viewer, id.toString()).contains("SonOfBlood"));
            repo.batchUpsertPlayerProfiles(List.of(new PlayerProfile(id, "PublicAgain", null, hidden.plusSeconds(60), true)));
            assertTrue(firstSeenLine(server, viewer, id.toString()).contains("PublicAgain"));
        } finally { MockBukkit.unmock(); }
    }

    @Test void historicalFallbackRequiresInspectAndNeverReplacesPublicResults() throws Exception {
        ServerMock server = MockBukkit.mock();
        try {
            PlayTimePlugin plugin = MockBukkit.load(PlayTimePlugin.class);
            PlayerMock viewer = server.addPlayer("Viewer");
            var permissions = viewer.addAttachment(plugin);
            permissions.setPermission("playtime.seen", true);
            permissions.setPermission("enthusiastaff.inspect", false);
            var repo = plugin.runtime().repository();
            var id = java.util.UUID.randomUUID();
            var old = Instant.now().minusSeconds(40 * 86400);
            repo.batchUpsertPlayerProfiles(List.of(new PlayerProfile(id, "OldPlayer", null, old)));
            assertTrue(firstSeenLine(server, viewer, "oldplayer").contains("No public last-seen record"));
            assertTrue(firstSeenLine(server, viewer, id.toString()).contains("No public last-seen record"));
            permissions.setPermission("enthusiastaff.inspect", true);
            assertTrue(viewer.performCommand("seen oldplayer"));
            permissions.setPermission("enthusiastaff.inspect", false);
            assertTrue(awaitSeenLine(server, viewer).contains("No public last-seen record"));
            permissions.setPermission("enthusiastaff.inspect", true);
            for (String key : List.of("oldplayer", id.toString())) {
                String line = firstSeenLine(server, viewer, key);
                assertTrue(line.contains("Staff history") && line.contains("OldPlayer") && line.contains("Last seen"), line);
            }
            repo.batchRecordJoins(List.of(new org.enthusia.playtime.data.PlaytimeRepository.JoinRecord(id, old)));
            repo.recordLastSeen(id, old.plusSeconds(5 * 86400));
            assertTrue(firstSeenLine(server, viewer, "OldPlayer").contains("35d "));
            assertTrue(firstSeenLine(server, viewer, "Unknown").contains("No public last-seen record"));
            repo.batchUpsertPlayerProfiles(List.of(new PlayerProfile(java.util.UUID.randomUUID(), "OldPlayer", null, old)));
            assertTrue(firstSeenLine(server, viewer, "OldPlayer").contains("Multiple players"));
            repo.batchUpsertPlayerProfiles(List.of(new PlayerProfile(id, "OldPlayer", null, old.plusSeconds(90), true)));
            String line = firstSeenLine(server, viewer, "OldPlayer");
            assertTrue(line.contains("Last seen") && !line.contains("Staff history"), line);
            permissions.setPermission("playtime.seen", false);
            assertTrue(firstSeenLine(server, viewer, id.toString()).contains("permission"));
        } finally { MockBukkit.unmock(); }
    }

    private String firstSeenLine(ServerMock server, PlayerMock viewer, String target) throws Exception {
        while (viewer.nextMessage() != null) { }
        assertTrue(viewer.performCommand("seen " + target));
        return awaitSeenLine(server, viewer);
    }

    private String awaitSeenLine(ServerMock server, PlayerMock viewer) throws Exception {
        for (int i = 0; i < 200; i++) {
            server.getScheduler().performTicks(1);
            Thread.sleep(10);
            String message;
            while ((message = viewer.nextMessage()) != null) {
                if (message.contains("[Playtime]")) return message;
            }
        }
        fail("No /seen result");
        return "";
    }
}
