package org.enthusia.playtime.gui;
import org.enthusia.playtime.PlayTimePlugin;
import org.enthusia.playtime.data.model.MinuteDelta;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.bukkit.inventory.Inventory;
import java.util.*; import java.nio.file.*; import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;
class PlayerUiReviewTest {
    static final net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer LEG = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.builder().character((char)167).hexColors().useUnusualXRepeatedCharacterHexFormat().build();
    static void snapshot(Map<String,String>s,String key,Inventory inv) {
        for(int i=0;i<inv.getSize();i++) {
            var it=inv.getItem(i); if(it==null||!it.hasItemMeta())continue;
            var meta=it.getItemMeta(); if(!meta.hasDisplayName()||meta.getDisplayName().isBlank())continue;
            s.put(key+"/"+i+"/name",LEG.serialize(meta.displayName()));
            if(meta.hasLore()){int j=0;for(var comp:meta.lore()) {String line=LEG.serialize(comp);if(!line.isBlank())s.put(key+"/"+i+"/lore"+(j++),line);}}
        }
    }
    @Test void reviewPublicInventorySurfaces() throws Exception {
        var server=MockBukkit.mock();
        try {
            var plugin=MockBukkit.load(PlayTimePlugin.class);
            var p=server.addPlayer("Aster"); var r=plugin.runtime(); var u=p.getUniqueId();
            r.repository().batchRecordMinutes(Map.of(u,new MinuteDelta(98,12)),Instant.now());
            r.readService().invalidatePlayer(u);
            for(int n=0;n<100&&r.readService().getLifetime(u).isEmpty();n++){server.getScheduler().performTicks(1);Thread.sleep(10);}
            assertTrue(r.readService().getLifetime(u).isPresent());
            var lines=new TreeMap<String,String>();
            var a=new PlaytimeMainGui(plugin,p); snapshot(lines,"main",a.getInventory());
            for(var metric:List.of("TOTAL","ACTIVE","AFK")){
                LeaderboardGui b=null;
                for(int n=0;n<80;n++) {
                    b=new LeaderboardGui(plugin,p,metric,"ALL",1);
                    var it=b.getInventory().getItem(9);
                    if(it!=null&&it.hasItemMeta()&&it.getItemMeta().getDisplayName().contains("Aster"))break;
                    server.getScheduler().performTicks(1);Thread.sleep(10);
                }
                snapshot(lines,"top_"+metric,b.getInventory());
            }
            assertTrue(lines.values().stream().anyMatch(s->s.contains("Selected")));
            assertTrue(lines.values().stream().anyMatch(s->s.contains("Rank:")));
            assertTrue(lines.values().stream().anyMatch(s->s.contains("Aster")));
            assertTrue(lines.get("main/13/name").startsWith(PlayerPalette.CREAM));
            assertTrue(lines.get("top_ACTIVE/5/lore0").startsWith(PlayerPalette.GOLD));
            assertTrue(lines.get("top_ACTIVE/5/name").indexOf((char)167 + "l") > 1);
            if (!Boolean.getBoolean("enthusia.review.capture")) return;
            Path evidence=Path.of("target","public-ui-review.tsv");Files.createDirectories(evidence.getParent());
            Files.write(evidence,lines.entrySet().stream().map(e->e.getKey()+"\t"+e.getValue()).toList());
        } finally{MockBukkit.unmock();}
    }
}