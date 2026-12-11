package org.enthusia.playtime.data.model;

import java.time.Instant;
import java.util.UUID;

public record PlayerProfile(UUID uuid,
                            String username,
                            String displayName,
                            Instant seenAt,
                            boolean publiclyObserved) {
    public PlayerProfile(UUID uuid, String username, String displayName, Instant seenAt) {
        this(uuid, username, displayName, seenAt, false);
    }
}
